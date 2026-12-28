"""Run unsigned Gradle tasks with diagnostics and bounded transport retries."""
import os
import re
import random
import subprocess
import sys
import tempfile
import time

# Gradle may hide the HTTP error behind "plugin not found" at normal verbosity.
TRANSIENT = re.compile(
    r'HTTP(?:/\d[.\d]*)? (?:408|429|500|502|503|504)\b|status code (?:408|429|500|502|503|504)\b'
    r'|(?:read|connect(?:ion)?) timed out|connection reset|temporary failure in name resolution',
    re.I,
)
RESOLUTION = re.compile(r'could not (?:resolve|download|get|head)|failed to get resource|plugin artifact', re.I)
FATAL = re.compile(
    r'verification failed|checksum|signature verification|compilation (?:error|failed)|'
    r'failing tests|tests completed, .*failed|lint found|detekt found|^e: |^.*Test > .* FAILED$', re.I | re.M,
)


def retryable(log):
    before, _, failure = log.rpartition('FAILURE: Build failed')
    if not RESOLUTION.search(failure) or FATAL.search(log):
        return False
    if TRANSIENT.search(failure):
        return True
    # For masked plugin failures, require a failed request for that marker.
    marker = re.search(r"could not resolve plugin artifact '([^']+)'", failure, re.I)
    if not marker or ':' not in marker[1]:
        return False
    module = marker[1].split(':')[1]
    return any(module in line and TRANSIENT.search(line) for line in before.splitlines())


def main(args):
    if any(key in os.environ for key in ('KEYSTORE_BASE64', 'TRUESIGHT_KEYSTORE', 'TRUESIGHT_STORE_PASSWORD',
                                         'TRUESIGHT_KEY_PASSWORD', 'TRUESIGHT_KEY_ALIAS')):
        raise SystemExit('Gradle diagnostics require an unsigned environment')
    for attempt in range(3):
        with tempfile.TemporaryFile(mode='w+', encoding='utf-8', errors='replace') as output:
            status = subprocess.run(['./gradlew', '--info', '--console=plain', *args],
                                    stdout=output, stderr=subprocess.STDOUT).returncode
            output.seek(0)
            log = output.read()
        if status == 0:
            print('\n'.join(log.splitlines()[-5:]))
            return 0
        print(log, flush=True)
        if attempt == 2 or not retryable(log):
            return status
        delay = 10 * 2 ** attempt + random.uniform(0, 5)
        print(f'Transient dependency failure. Retrying in {delay:.1f}s.', flush=True)
        time.sleep(delay)


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
