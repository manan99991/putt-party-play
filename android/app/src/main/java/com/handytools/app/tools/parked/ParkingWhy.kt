package com.handytools.app.tools.parked

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton

/**
 * Shown once, right before Android's own location prompt, when someone turns on "Save my spot automatically"
 * (the iPhone's ParkingWhyAlways): why "Allow all the time", and that it stays private, in plain words — because the
 * system prompt can't explain itself.
 */
@Composable
fun ParkingWhyBackground(onContinue: () -> Unit, onCancel: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp).testTag("parked-why"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(Icons.Filled.LocationOn, contentDescription = null, tint = HandyColors.Accent, modifier = Modifier.size(44.dp))
        Text(I18n.t("Find your car without lifting a finger"), fontSize = 22.sp, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground)
        row(Icons.Filled.LocationOn, I18n.t("Why \"Allow all the time\""),
            I18n.t("Your spot has to be saved the moment you park, even when Tenzy is closed. That only works with location allowed all the time."))
        row(Icons.Filled.Lock, I18n.t("It stays on your phone"),
            I18n.t("Your location is never uploaded, sold or shared. Tenzy has no servers that could see it."))
        row(Icons.Filled.BatteryFull, I18n.t("Light on battery"),
            I18n.t("Your phone wakes Tenzy only when you start or stop driving. GPS isn't running in between."))
        row(Icons.Filled.TouchApp, I18n.t("What to tap"),
            I18n.t("Choose your location, then \"Allow all the time\" on the next screen."))
        Spacer(Modifier.size(4.dp))
        HPrimaryButton("Continue", modifier = Modifier.fillMaxWidth().testTag("parked-why-continue")) { onContinue() }
        HSecondaryButton("Not now", modifier = Modifier.fillMaxWidth().testTag("parked-why-later")) { onCancel() }
    }
}

@Composable
private fun row(icon: ImageVector, title: String, body: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = HandyColors.Accent, modifier = Modifier.size(22.dp))
        Column {
            Text(title, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
            Text(body, fontSize = 13.sp, color = Handy.palette.textSecondary)
        }
    }
}
