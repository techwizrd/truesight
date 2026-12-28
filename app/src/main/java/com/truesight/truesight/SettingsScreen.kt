package com.truesight.truesight

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

@Composable
internal fun SettingsScreenContent(
    uiState: CleanerUiState,
    cleanerViewModel: CleanerViewModel,
    page: RulePage?,
    open: (RulePage) -> Unit
) {
    val title = stringResource(page?.title ?: R.string.cleaning_preferences_title)
    val state = rememberSaveableStateHolder()
    state.SaveableStateProvider(page?.name ?: "settings") {
        Column(
            Modifier.semantics { paneTitle = title }.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (page == null) {
                SettingsIndex(uiState.policy, cleanerViewModel, open)
            } else {
                SettingsGroup { Rules(page, uiState.policy, cleanerViewModel::onPolicyChanged) }
            }
        }
    }
}

@Composable
private fun SettingsIndex(policy: CleanerPolicy, model: CleanerViewModel, open: (RulePage) -> Unit) {
    val context = LocalContext.current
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
        RulePage.entries.forEachIndexed { index, page ->
            if (index > 0) HorizontalDivider()
            SettingsRow(page.title) { open(page) }
        }
    }
    SectionTitle(R.string.settings_about)
    SettingsGroup {
        SettingsRow(R.string.privacy_policy, onClick = model::openPrivacy)
        SettingsRow(R.string.open_source_notices, onClick = model::openNotices)
        SettingsRow(R.string.report_issue) { openUrl(context, ISSUE_ENDPOINT) }
    }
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
private fun SettingsRow(title: Int, expanded: Boolean? = null, disclosure: Boolean = false, onClick: () -> Unit) {
    val state = stringResource(if (expanded == true) R.string.expanded else R.string.collapsed)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 52.dp)
            .semantics { if (expanded != null) stateDescription = state },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(title),
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            style = if (disclosure) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyLarge,
            color = if (disclosure) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
        val icon = when {
            expanded == true -> Icons.Default.KeyboardArrowUp
            disclosure -> Icons.Default.KeyboardArrowDown
            else -> Icons.AutoMirrored.Filled.KeyboardArrowRight
        }
        Icon(icon, contentDescription = null)
    }
}

@Composable
private fun Rule(page: RulePage, label: Int, saved: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    SettingsToggleRow(
        label,
        enabled && saved,
        enabled = enabled,
        accessibleLabel = stringResource(R.string.provider_setting, stringResource(page.title), stringResource(label)),
        onCheckedChange = change
    )
}

@Composable
private fun Rules(page: RulePage, p: CleanerPolicy, update: (CleanerPolicy) -> Unit) {
    when (page) {
        RulePage.General -> {
            SettingsToggleRow(R.string.setting_strip_utm, p.utmTrackingStripEnabled) { update(p.copy(utmTrackingStripEnabled = it)) }
            Summary(R.string.setting_strip_utm_hint)
        }
        RulePage.Vendors -> VendorRules(p, update)
        RulePage.Amazon -> {
            Rule(page, R.string.setting_follow_redirects, p.amazonRedirectEnabled, p.canFollowRedirects) { update(p.copy(amazonRedirectEnabled = it)) }
            Rule(page, R.string.unwrap_redirects, p.amazonUnwrapEnabled) { update(p.copy(amazonUnwrapEnabled = it)) }
            Rule(page, R.string.setting_strip_parameters, p.amazonStripEnabled) { update(p.copy(amazonStripEnabled = it)) }
            Rule(page, R.string.setting_remove_amazon_affiliate_tag, p.amazonRemoveAffiliateTagEnabled, p.amazonStripEnabled) { update(p.copy(amazonRemoveAffiliateTagEnabled = it)) }
        }
        RulePage.Amp -> {
            Rule(page, R.string.unwrap_redirects, p.ampCacheRedirectEnabled) { update(p.copy(ampCacheRedirectEnabled = it)) }
            Rule(page, R.string.setting_strip_parameters, p.ampCacheStripEnabled) { update(p.copy(ampCacheStripEnabled = it)) }
        }
        RulePage.Bluesky -> {
            Rule(page, R.string.find_pages, p.blueskyPagesEnabled, p.canFindPages) { update(p.copy(blueskyPagesEnabled = it)) }
        }
        RulePage.Facebook -> {
            Rule(page, R.string.unwrap_redirects, p.facebookUnwrapEnabled) { update(p.copy(facebookUnwrapEnabled = it)) }
        }
        RulePage.GoogleSearch -> {
            Rule(page, R.string.unwrap_redirects, p.googleSearchUnwrapEnabled) { update(p.copy(googleSearchUnwrapEnabled = it)) }
        }
        RulePage.GoogleShare -> {
            Rule(page, R.string.setting_follow_redirects, p.googleShareRedirectEnabled, p.canFollowRedirects) { update(p.copy(googleShareRedirectEnabled = it)) }
            Rule(page, R.string.unwrap_redirects, p.googleShareUnwrapEnabled) { update(p.copy(googleShareUnwrapEnabled = it)) }
            Rule(page, R.string.setting_strip_parameters, p.googleShareStripEnabled) { update(p.copy(googleShareStripEnabled = it)) }
        }
        RulePage.HackerNews -> {
            Rule(page, R.string.find_pages, p.hackerNewsPagesEnabled, p.canFindPages) { update(p.copy(hackerNewsPagesEnabled = it)) }
        }
        RulePage.Instagram -> {
            Rule(page, R.string.setting_strip_parameters, p.instagramStripEnabled) { update(p.copy(instagramStripEnabled = it)) }
        }
        RulePage.Lobsters -> {
            Rule(page, R.string.find_pages, p.lobstersPagesEnabled, p.canFindPages) { update(p.copy(lobstersPagesEnabled = it)) }
        }
        RulePage.Reddit -> {
            Rule(page, R.string.setting_follow_redirects, p.redditRedirectEnabled, p.canFollowRedirects) { update(p.copy(redditRedirectEnabled = it)) }
            Rule(page, R.string.find_pages, p.redditPagesEnabled, p.canFindPages) { update(p.copy(redditPagesEnabled = it)) }
            Rule(page, R.string.unwrap_redirects, p.redditUnwrapEnabled) { update(p.copy(redditUnwrapEnabled = it)) }
            Rule(page, R.string.setting_strip_parameters, p.redditStripEnabled) { update(p.copy(redditStripEnabled = it)) }
        }
    }
    RuleHints(page, p)
}

@Composable
private fun RuleHints(page: RulePage, p: CleanerPolicy) {
    val redirects = page in setOf(RulePage.GoogleShare, RulePage.Amazon, RulePage.Reddit)
    val pages = page in setOf(RulePage.Reddit, RulePage.HackerNews, RulePage.Lobsters, RulePage.Bluesky)
    if ((redirects || pages) && !p.remoteResolutionEnabled) {
        Summary(R.string.enable_online)
    } else {
        if (redirects && !p.canFollowRedirects) Summary(R.string.enable_redirects)
        if (pages && !p.canFindPages) Summary(R.string.enable_pages)
    }
    if (redirects || page in setOf(RulePage.Amp, RulePage.GoogleSearch, RulePage.Facebook)) {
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
