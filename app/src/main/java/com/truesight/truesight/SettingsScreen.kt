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
internal fun SettingsScreenContent(uiState: CleanerUiState, cleanerViewModel: CleanerViewModel) {
    val policy = uiState.policy
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OnlineChecks(policy.remoteResolutionEnabled) {
            cleanerViewModel.onPolicyChanged(policy.copy(remoteResolutionEnabled = it))
        }
        SectionTitle(R.string.cleaning_rules)
        SettingsGroup {
            domainPolicySections.forEach { section ->
                RuleSection(section.titleResId) {
                    DomainRules(section, policy, cleanerViewModel::onPolicyChanged)
                }
                HorizontalDivider()
            }
            RuleSection(R.string.settings_general_tracking_title) {
                SettingsToggleRow(R.string.setting_strip_utm, policy.utmTrackingStripEnabled) {
                    cleanerViewModel.onPolicyChanged(policy.copy(utmTrackingStripEnabled = it))
                }
                Summary(R.string.setting_strip_utm_hint)
            }
            HorizontalDivider()
            RuleSection(R.string.settings_ad_tracking_title) {
                VendorRules(policy, cleanerViewModel::onPolicyChanged)
            }
        }
        SectionTitle(R.string.settings_about)
        SettingsRow(R.string.privacy_policy, onClick = cleanerViewModel::openPrivacy)
        SettingsRow(R.string.open_source_notices, onClick = cleanerViewModel::openNotices)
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

@Composable
internal fun OnlineChecks(checked: Boolean, onChange: (Boolean) -> Unit) {
    var details by rememberSaveable { mutableStateOf(false) }
    SettingsGroup {
        SettingsToggleRow(
            labelResId = if (checked) R.string.online_checks_on else R.string.online_checks_off,
            checked = checked,
            accessibleLabel = stringResource(R.string.setting_remote_resolution),
            modifier = Modifier.testTag("online_checks"),
            onCheckedChange = onChange
        )
        Summary(if (checked) R.string.online_checks_enabled else R.string.online_checks_disabled)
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
private fun RuleSection(title: Int, content: @Composable () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    SettingsRow(title, expanded) { expanded = !expanded }
    AnimatedVisibility(expanded) {
        Column(Modifier.padding(start = 8.dp, bottom = 8.dp)) { content() }
    }
}

@Composable
private fun DomainRules(section: DomainPolicySection, policy: CleanerPolicy, update: (CleanerPolicy) -> Unit) {
    val provider = stringResource(section.titleResId)
    SettingsToggleRow(
        R.string.setting_follow_redirects,
        section.redirectEnabled(policy),
        accessibleLabel = stringResource(R.string.provider_setting, provider, stringResource(R.string.setting_follow_redirects))
    ) { update(section.updateRedirect(policy, it)) }
    SettingsToggleRow(
        R.string.setting_strip_parameters,
        section.stripEnabled(policy),
        accessibleLabel = stringResource(R.string.provider_setting, provider, stringResource(R.string.setting_strip_parameters))
    ) { update(section.updateStrip(policy, it)) }
    if (section.showAmazonAffiliateToggle) {
        SettingsToggleRow(R.string.setting_remove_amazon_affiliate_tag, policy.amazonRemoveAffiliateTagEnabled) {
            update(policy.copy(amazonRemoveAffiliateTagEnabled = it))
        }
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

private data class DomainPolicySection(
    val titleResId: Int,
    val redirectEnabled: (CleanerPolicy) -> Boolean,
    val stripEnabled: (CleanerPolicy) -> Boolean,
    val updateRedirect: (CleanerPolicy, Boolean) -> CleanerPolicy,
    val updateStrip: (CleanerPolicy, Boolean) -> CleanerPolicy,
    val showAmazonAffiliateToggle: Boolean = false
)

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

private val domainPolicySections = listOf(
    DomainPolicySection(
        titleResId = R.string.domain_google_share,
        redirectEnabled = { it.googleShareRedirectEnabled },
        stripEnabled = { it.googleShareStripEnabled },
        updateRedirect = { policy, enabled -> policy.copy(googleShareRedirectEnabled = enabled) },
        updateStrip = { policy, enabled -> policy.copy(googleShareStripEnabled = enabled) }
    ),
    DomainPolicySection(
        titleResId = R.string.domain_reddit,
        redirectEnabled = { it.redditRedirectEnabled },
        stripEnabled = { it.redditStripEnabled },
        updateRedirect = { policy, enabled -> policy.copy(redditRedirectEnabled = enabled) },
        updateStrip = { policy, enabled -> policy.copy(redditStripEnabled = enabled) }
    ),
    DomainPolicySection(
        titleResId = R.string.domain_amazon,
        redirectEnabled = { it.amazonRedirectEnabled },
        stripEnabled = { it.amazonStripEnabled },
        updateRedirect = { policy, enabled -> policy.copy(amazonRedirectEnabled = enabled) },
        updateStrip = { policy, enabled -> policy.copy(amazonStripEnabled = enabled) },
        showAmazonAffiliateToggle = true
    ),
    DomainPolicySection(
        titleResId = R.string.domain_instagram,
        redirectEnabled = { it.instagramRedirectEnabled },
        stripEnabled = { it.instagramStripEnabled },
        updateRedirect = { policy, enabled -> policy.copy(instagramRedirectEnabled = enabled) },
        updateStrip = { policy, enabled -> policy.copy(instagramStripEnabled = enabled) }
    ),
    DomainPolicySection(
        titleResId = R.string.domain_amp_cache,
        redirectEnabled = { it.ampCacheRedirectEnabled },
        stripEnabled = { it.ampCacheStripEnabled },
        updateRedirect = { policy, enabled -> policy.copy(ampCacheRedirectEnabled = enabled) },
        updateStrip = { policy, enabled -> policy.copy(ampCacheStripEnabled = enabled) }
    )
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
    )
)
