#!/usr/bin/env python3
"""Keep the hosted privacy policy identical to the policy bundled in the app."""
from html import escape
from pathlib import Path
import sys

root = Path(__file__).resolve().parents[1]
source = (root / 'app/src/main/assets/privacy.txt').read_text()
paragraphs = source.strip().split('\n\n')
body = '\n'.join('<p>' + escape(p).replace('\n', '<br>') + '</p>' for p in paragraphs)
page = '''<!doctype html>
<html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Truesight privacy policy</title>
<style>body{font:1.1rem/1.6 system-ui,sans-serif;max-width:48rem;margin:3rem auto;padding:0 1.2rem;color:#192b28;background:#fafdfb}p:first-child{font-size:1.8rem;font-weight:700}a{color:#096956}</style>
<main>''' + body + '</main></html>\n'
target = root / 'docs/privacy.html'
if '--check' in sys.argv:
    if not target.exists() or target.read_text() != page:
        raise SystemExit('Hosted privacy policy differs; run python3 scripts/render_privacy.py')
else:
    target.write_text(page)
