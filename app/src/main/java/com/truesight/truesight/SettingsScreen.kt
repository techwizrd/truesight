package com.truesight.truesight

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

private const val CACHE_CONFIRMATION_MS = 3000L
private const val EXPANDED_ARROW_DEGREES = 180f

@Composable
internal fun SettingsScreenContent(
    policy: CleanerPolicy,
    model: CleanerViewModel,
    reporting: Boolean,
    onReportIssue: () -> Unit
) {
    val title = stringResource(R.string.cleaning_preferences_title)
    Column(
        Modifier.semantics { paneTitle = title }.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsIndex(policy, model, reporting, onReportIssue)
    }
}

@Composable
private fun SettingsIndex(policy: CleanerPolicy, model: CleanerViewModel, reporting: Boolean, onReportIssue: () -> Unit) {
    OnlineChecks(policy.remoteResolutionEnabled, policy) {
        model.onPolicyChanged(policy.copy(remoteResolutionEnabled = it))
    }
    SectionTitle(R.string.online_options)
    SettingsGroup {
        val enabled = policy.remoteResolutionEnabled
        SettingsToggleRow(R.string.setting_follow_redirects, policy.canFollowRedirects, enabled = enabled) {
            model.onPolicyChanged(policy.copy(followRedirectsEnabled = it))
        }
        SettingsToggleRow(R.string.check_homepages, policy.canCheckHomepages, enabled = enabled) {
            model.onPolicyChanged(policy.copy(homepageChecksEnabled = it))
        }
        SettingsToggleRow(R.string.find_pages, policy.canFindPages, enabled = enabled) {
            model.onPolicyChanged(policy.copy(findLinkedPagesEnabled = it))
        }
        if (!enabled) Summary(R.string.enable_online)
    }
    SectionTitle(R.string.cleaning_rules)
    SettingsGroup {
        RuleSection.entries.forEachIndexed { index, section ->
            if (index > 0) HorizontalDivider()
            var expanded by rememberSaveable { mutableStateOf(false) }
            SettingsRow(section.title, expanded) { expanded = !expanded }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(start = 16.dp, bottom = 8.dp)) {
                    Rules(section, policy, model::onPolicyChanged)
                }
            }
        }
    }
    AdvancedSettings(policy, model::onPolicyChanged)
    SectionTitle(R.string.settings_about)
    SettingsGroup {
        SettingsRow(R.string.privacy_policy, onClick = model::openPrivacy)
        SettingsRow(R.string.open_source_notices, onClick = model::openNotices)
        val reportRow = remember { BringIntoViewRequester() }
        var wasReporting by remember { mutableStateOf(reporting) }
        LaunchedEffect(reporting) {
            if (wasReporting && !reporting) reportRow.bringIntoView()
            wasReporting = reporting
        }
        SettingsRow(R.string.report_issue, modifier = Modifier.bringIntoViewRequester(reportRow), onClick = onReportIssue)
    }
}

@Composable
private fun AdvancedSettings(policy: CleanerPolicy, update: (CleanerPolicy) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    SettingsGroup {
        SettingsRow(R.string.advanced_settings, expanded) { expanded = !expanded }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(bottom = 8.dp)) {
                NumberPreference(Limit.Embedded, policy.embeddedRedirectDepth) {
                    update(policy.copy(embeddedRedirectDepth = it))
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                NumberPreference(Limit.Network, policy.networkRedirectDepth, policy.canFollowRedirects) {
                    update(policy.copy(networkRedirectDepth = it))
                }
                if (policy.remoteResolutionEnabled && !policy.canFollowRedirects) Summary(R.string.enable_redirects)
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                NumberPreference(Limit.Timeout, policy.resolutionTimeoutSeconds, policy.remoteResolutionEnabled) {
                    update(policy.copy(resolutionTimeoutSeconds = it))
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                NumberPreference(Limit.Cache, policy.cacheMinutes, policy.remoteResolutionEnabled) {
                    update(policy.copy(cacheMinutes = it))
                }
                if (!policy.remoteResolutionEnabled) Summary(R.string.enable_online)
                ClearCacheAction()
            }
        }
    }
}

@Composable
private fun ClearCacheAction() {
    var cleared by remember { mutableStateOf(false) }
    val accessibility = LocalAccessibilityManager.current
    TextButton(
        onClick = {
            RemoteRedirectFollower.clearCache()
            cleared = true
        },
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Text(stringResource(if (cleared) R.string.cache_cleared else R.string.clear_cache))
    }
    if (cleared) {
        LaunchedEffect(Unit) {
            delay(accessibility?.calculateRecommendedTimeoutMillis(CACHE_CONFIRMATION_MS, containsText = true) ?: CACHE_CONFIRMATION_MS)
            cleared = false
        }
    }
}

private enum class Limit(
    val title: Int,
    val hint: Int,
    val field: Int = R.string.depth_limit,
    val range: IntRange = CleanerPolicy.redirectDepthRange,
    val default: Int = CleanerPolicy.defaultRedirectDepth
) {
    Embedded(R.string.embedded_depth, R.string.embedded_depth_hint),
    Network(R.string.network_depth, R.string.network_depth_hint),
    Timeout(R.string.resolution_timeout, R.string.timeout_hint, R.string.timeout_label, CleanerPolicy.timeoutRange, CleanerPolicy.defaultTimeoutSeconds),
    Cache(R.string.cache_duration, R.string.cache_hint, R.string.cache_label, CleanerPolicy.cacheRange, CleanerPolicy.defaultCacheMinutes)
}

@Composable
private fun NumberPreference(limit: Limit, value: Int, enabled: Boolean = true, change: (Int) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val label = stringResource(limit.title)
    val display = when (limit) {
        Limit.Timeout -> pluralStringResource(R.plurals.timeout_seconds, value, value)
        Limit.Cache -> if (value == 0) stringResource(R.string.cache_off) else pluralStringResource(R.plurals.cache_minutes, value, value)
        else -> value.toString()
    }
    Column(
        Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button) { editing = true }
            .padding(vertical = 8.dp).heightIn(min = 48.dp)
    ) {
        Text(
            stringResource(R.string.limit_current, label, display),
            style = MaterialTheme.typography.titleSmall,
            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Summary(limit.hint)
    }
    if (editing && enabled) {
        NumberDialog(limit, value, onDismiss = { editing = false }) { number ->
            editing = false
            if (number != value) change(number)
        }
    }
}

@Composable
private fun NumberDialog(limit: Limit, value: Int, onDismiss: () -> Unit, save: (Int) -> Unit) {
    val range = limit.range
    val focus = remember { FocusRequester() }
    var input by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        val text = value.toString()
        mutableStateOf(TextFieldValue(text, TextRange(0, text.length)))
    }
    val number = input.text.toIntOrNull()?.takeIf { it in range && input.text.all(Char::isDigit) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(limit.title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("advanced_value"),
                    label = { Text(stringResource(limit.field)) },
                    supportingText = {
                        Text(stringResource(R.string.depth_range, range.first, range.last, limit.default))
                    },
                    isError = number == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { number?.let(save) })
                )
                TextButton(onClick = { save(limit.default) }) { Text(stringResource(R.string.reset_depth)) }
            }
            LaunchedEffect(focus) { focus.requestFocus() }
        },
        confirmButton = {
            TextButton(enabled = number != null, onClick = { number?.let(save) }) { Text(stringResource(R.string.save_depth)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { content() }
    }
}

@Composable
private fun SectionTitle(title: Int) {
    Text(
        stringResource(title),
        modifier = Modifier.semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLarge
    )
}

@Composable
private fun Summary(text: Int) {
    Text(
        stringResource(text),
        modifier = Modifier.padding(vertical = 6.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private fun allChecksEnabled(p: CleanerPolicy) = p.canFollowRedirects && p.canCheckHomepages && p.canFindPages

internal fun onlineSummary(policy: CleanerPolicy): Int = with(policy) {
    when {
        !remoteResolutionEnabled -> R.string.online_checks_disabled
        allChecksEnabled(policy) -> R.string.online_checks_enabled
        canFollowRedirects && canCheckHomepages -> R.string.redirects_and_homepages
        canFollowRedirects && canFindPages -> R.string.redirects_and_pages
        canCheckHomepages && canFindPages -> R.string.homepages_and_pages
        canFollowRedirects -> R.string.redirects_only
        canCheckHomepages -> R.string.homepages_only
        canFindPages -> R.string.pages_only
        else -> R.string.no_checks_selected
    }
}

@Composable
internal fun OnlineChecks(checked: Boolean, policy: CleanerPolicy = CleanerPolicy(remoteResolutionEnabled = checked), onChange: (Boolean) -> Unit) {
    var details by rememberSaveable { mutableStateOf(false) }
    SettingsGroup {
        SettingsToggleRow(
            labelResId = if (checked) R.string.online_checks_on else R.string.online_checks_off,
            checked = checked,
            accessibleLabel = stringResource(R.string.setting_remote_resolution),
            modifier = Modifier.testTag("online_checks"),
            onCheckedChange = onChange
        )
        Summary(onlineSummary(policy))
        SettingsRow(R.string.how_checks_work, details, disclosure = true) { details = !details }
        AnimatedVisibility(details) { Summary(R.string.setting_remote_resolution_hint) }
    }
}

@Composable
private fun SettingsRow(
    title: Int,
    expanded: Boolean? = null,
    disclosure: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val state = stringResource(if (expanded == true) R.string.expanded else R.string.collapsed)
    Row(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp)
            .semantics { if (expanded != null) stateDescription = state },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(title),
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            style = if (disclosure) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyLarge,
            color = if (disclosure) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
        if (expanded == null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        } else {
            val angle by animateFloatAsState(if (expanded) EXPANDED_ARROW_DEGREES else 0f, label = "Disclosure")
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.rotate(angle))
        }
    }
}

@Composable
private fun Rule(section: RuleSection, label: Int, saved: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    SettingsToggleRow(
        label,
        enabled && saved,
        enabled = enabled,
        accessibleLabel = stringResource(R.string.provider_setting, stringResource(section.title), stringResource(label)),
        onCheckedChange = change
    )
}

@Composable
private fun Rules(section: RuleSection, p: CleanerPolicy, update: (CleanerPolicy) -> Unit) {
    when (section) {
        RuleSection.General -> {
            SettingsToggleRow(R.string.setting_strip_utm, p.utmTrackingStripEnabled) { update(p.copy(utmTrackingStripEnabled = it)) }
            Summary(R.string.setting_strip_utm_hint)
        }
        RuleSection.Vendors -> VendorRules(p, update)
        RuleSection.Amazon -> {
            Rule(section, R.string.setting_follow_redirects, p.amazonRedirectEnabled, p.canFollowRedirects) { update(p.copy(amazonRedirectEnabled = it)) }
            Rule(section, R.string.unwrap_redirects, p.amazonUnwrapEnabled) { update(p.copy(amazonUnwrapEnabled = it)) }
            Rule(section, R.string.setting_strip_parameters, p.amazonStripEnabled) { update(p.copy(amazonStripEnabled = it)) }
            Rule(section, R.string.setting_remove_amazon_affiliate_tag, p.amazonRemoveAffiliateTagEnabled, p.amazonStripEnabled) { update(p.copy(amazonRemoveAffiliateTagEnabled = it)) }
        }
        RuleSection.Amp -> {
            Rule(section, R.string.unwrap_redirects, p.ampCacheRedirectEnabled) { update(p.copy(ampCacheRedirectEnabled = it)) }
            Rule(section, R.string.setting_strip_parameters, p.ampCacheStripEnabled) { update(p.copy(ampCacheStripEnabled = it)) }
        }
        RuleSection.Bluesky -> {
            Rule(section, R.string.find_pages, p.blueskyPagesEnabled, p.canFindPages) { update(p.copy(blueskyPagesEnabled = it)) }
        }
        RuleSection.Facebook -> {
            Rule(section, R.string.unwrap_redirects, p.facebookUnwrapEnabled) { update(p.copy(facebookUnwrapEnabled = it)) }
        }
        RuleSection.GoogleSearch -> {
            Rule(section, R.string.unwrap_redirects, p.googleSearchUnwrapEnabled) { update(p.copy(googleSearchUnwrapEnabled = it)) }
        }
        RuleSection.GoogleShare -> {
            Rule(section, R.string.setting_follow_redirects, p.googleShareRedirectEnabled, p.canFollowRedirects) { update(p.copy(googleShareRedirectEnabled = it)) }
            Rule(section, R.string.unwrap_redirects, p.googleShareUnwrapEnabled) { update(p.copy(googleShareUnwrapEnabled = it)) }
            Rule(section, R.string.setting_strip_parameters, p.googleShareStripEnabled) { update(p.copy(googleShareStripEnabled = it)) }
        }
        RuleSection.HackerNews -> {
            Rule(section, R.string.find_pages, p.hackerNewsPagesEnabled, p.canFindPages) { update(p.copy(hackerNewsPagesEnabled = it)) }
        }
        RuleSection.Instagram -> {
            Rule(section, R.string.setting_strip_parameters, p.instagramStripEnabled) { update(p.copy(instagramStripEnabled = it)) }
        }
        RuleSection.Lobsters -> {
            Rule(section, R.string.find_pages, p.lobstersPagesEnabled, p.canFindPages) { update(p.copy(lobstersPagesEnabled = it)) }
        }
        RuleSection.Reddit -> {
            Rule(section, R.string.setting_follow_redirects, p.redditRedirectEnabled, p.canFollowRedirects) { update(p.copy(redditRedirectEnabled = it)) }
            Rule(section, R.string.find_pages, p.redditPagesEnabled, p.canFindPages) { update(p.copy(redditPagesEnabled = it)) }
            Rule(section, R.string.unwrap_redirects, p.redditUnwrapEnabled) { update(p.copy(redditUnwrapEnabled = it)) }
            Rule(section, R.string.setting_strip_parameters, p.redditStripEnabled) { update(p.copy(redditStripEnabled = it)) }
        }
    }
    RuleHints(section, p)
}

@Composable
private fun RuleHints(section: RuleSection, p: CleanerPolicy) {
    val redirects = section in setOf(RuleSection.GoogleShare, RuleSection.Amazon, RuleSection.Reddit)
    val pages = section in setOf(RuleSection.Reddit, RuleSection.HackerNews, RuleSection.Lobsters, RuleSection.Bluesky)
    if ((redirects || pages) && !p.remoteResolutionEnabled) {
        Summary(R.string.enable_online)
    } else {
        if (redirects && !p.canFollowRedirects) Summary(R.string.enable_redirects)
        if (pages && !p.canFindPages) Summary(R.string.enable_pages)
    }
    if (redirects || section in setOf(RuleSection.Amp, RuleSection.GoogleSearch, RuleSection.Facebook)) {
        Summary(R.string.unwrap_hint)
    }
}

@Composable
private fun VendorRules(policy: CleanerPolicy, update: (CleanerPolicy) -> Unit) {
    val tracking = policy.adTracking
    adVendorSections.forEach { vendor ->
        Text(stringResource(vendor.titleResId), Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.labelLarge)
        SettingsToggleRow(vendor.toggleResId, vendor.isEnabled(tracking)) {
            update(policy.copy(adTracking = vendor.update(tracking, it)))
        }
        vendor.extraToggle?.let { extra ->
            SettingsToggleRow(extra.labelResId, extra.isEnabled(tracking), enabled = extra.enabled(tracking)) {
                update(policy.copy(adTracking = extra.update(tracking, it)))
            }
        }
    }
}

@Composable
internal fun SettingsToggleRow(
    labelResId: Int,
    checked: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accessibleLabel: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier.fillMaxWidth().toggleable(
            value = checked,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = onCheckedChange
        ).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val label = if (accessibleLabel == null) {
            Modifier
        } else {
            Modifier.clearAndSetSemantics { contentDescription = accessibleLabel }
        }
        Box(Modifier.weight(1f).then(label).padding(end = 12.dp, top = 8.dp, bottom = 8.dp)) {
            Text(
                stringResource(labelResId),
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                style = if (labelResId == R.string.online_checks_on || labelResId == R.string.online_checks_off) {
                    MaterialTheme.typography.titleMedium
                } else {
                    MaterialTheme.typography.bodyMedium
                }
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null,
            thumbContent = if (checked) {
                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
            } else {
                null
            }
        )
    }
}

private data class AdVendorSection(
    val titleResId: Int,
    val toggleResId: Int,
    val isEnabled: (AdTrackingPolicy) -> Boolean,
    val update: (AdTrackingPolicy, Boolean) -> AdTrackingPolicy,
    val extraToggle: AdVendorExtraToggle? = null
)

private data class AdVendorExtraToggle(
    val labelResId: Int,
    val isEnabled: (AdTrackingPolicy) -> Boolean,
    val enabled: (AdTrackingPolicy) -> Boolean,
    val update: (AdTrackingPolicy, Boolean) -> AdTrackingPolicy
)

private val adVendorSections = listOf(
    AdVendorSection(
        titleResId = R.string.vendor_google_ads,
        toggleResId = R.string.setting_strip_google_ads,
        isEnabled = { it.googleEnabled },
        update = { adTracking, enabled -> adTracking.copy(googleEnabled = enabled) },
        extraToggle = AdVendorExtraToggle(
            labelResId = R.string.setting_aggressive_google_ads_stripping,
            isEnabled = { it.googleAggressiveEnabled },
            enabled = { it.googleEnabled },
            update = { adTracking, enabled -> adTracking.copy(googleAggressiveEnabled = enabled) }
        )
    ),
    AdVendorSection(
        titleResId = R.string.vendor_meta_ads,
        toggleResId = R.string.setting_strip_meta_ads,
        isEnabled = { it.metaEnabled },
        update = { adTracking, enabled -> adTracking.copy(metaEnabled = enabled) }
    ),
    AdVendorSection(
        titleResId = R.string.vendor_microsoft_ads,
        toggleResId = R.string.setting_strip_microsoft_ads,
        isEnabled = { it.microsoftEnabled },
        update = { adTracking, enabled -> adTracking.copy(microsoftEnabled = enabled) }
    ),
    AdVendorSection(
        titleResId = R.string.vendor_tiktok_ads,
        toggleResId = R.string.setting_strip_tiktok_ads,
        isEnabled = { it.tiktokEnabled },
        update = { adTracking, enabled -> adTracking.copy(tiktokEnabled = enabled) }
    ),
    AdVendorSection(
        titleResId = R.string.vendor_twitter_ads,
        toggleResId = R.string.setting_strip_twitter_ads,
        isEnabled = { it.twitterEnabled },
        update = { adTracking, enabled -> adTracking.copy(twitterEnabled = enabled) }
    ),
    AdVendorSection(
        titleResId = R.string.vendor_linkedin_ads,
        toggleResId = R.string.setting_strip_linkedin_ads,
        isEnabled = { it.linkedInEnabled },
        update = { adTracking, enabled -> adTracking.copy(linkedInEnabled = enabled) }
    ),
    AdVendorSection(
        titleResId = R.string.vendor_pinterest_ads,
        toggleResId = R.string.setting_strip_pinterest_ads,
        isEnabled = { it.pinterestEnabled },
        update = { adTracking, enabled -> adTracking.copy(pinterestEnabled = enabled) }
    ),
    AdVendorSection(
        titleResId = R.string.vendor_snapchat_ads,
        toggleResId = R.string.setting_strip_snapchat_ads,
        isEnabled = { it.snapchatEnabled },
        update = { adTracking, enabled -> adTracking.copy(snapchatEnabled = enabled) }
    ),
    AdVendorSection(
        titleResId = R.string.vendor_triple_whale,
        toggleResId = R.string.setting_strip_triple_whale,
        isEnabled = { it.tripleWhaleEnabled },
        update = { adTracking, enabled -> adTracking.copy(tripleWhaleEnabled = enabled) }
    ),
    AdVendorSection(
        titleResId = R.string.vendor_klaviyo,
        toggleResId = R.string.setting_strip_klaviyo,
        isEnabled = { it.klaviyoEnabled },
        update = { adTracking, enabled -> adTracking.copy(klaviyoEnabled = enabled) }
    ),
    AdVendorSection(
        titleResId = R.string.vendor_wicked_reports,
        toggleResId = R.string.setting_strip_wicked_reports,
        isEnabled = { it.wickedReportsEnabled },
        update = { adTracking, enabled -> adTracking.copy(wickedReportsEnabled = enabled) }
    ),
    AdVendorSection(
        titleResId = R.string.vendor_hubspot,
        toggleResId = R.string.setting_strip_hubspot,
        isEnabled = { it.hubSpotEnabled },
        update = { adTracking, enabled -> adTracking.copy(hubSpotEnabled = enabled) }
    ),
    AdVendorSection(
        titleResId = R.string.vendor_northbeam,
        toggleResId = R.string.setting_strip_northbeam,
        isEnabled = { it.northbeamEnabled },
        update = { adTracking, enabled -> adTracking.copy(northbeamEnabled = enabled) }
    ),
    AdVendorSection(
        titleResId = R.string.vendor_hyros,
        toggleResId = R.string.setting_strip_hyros,
        isEnabled = { it.hyrosEnabled },
        update = { adTracking, enabled -> adTracking.copy(hyrosEnabled = enabled) }
    ),
    AdVendorSection(
        titleResId = R.string.vendor_rockerbox,
        toggleResId = R.string.setting_strip_rockerbox,
        isEnabled = { it.rockerboxEnabled },
        update = { adTracking, enabled -> adTracking.copy(rockerboxEnabled = enabled) }
    )
)
