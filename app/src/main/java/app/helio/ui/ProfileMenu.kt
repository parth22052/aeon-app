package app.helio.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.helio.data.Picture
import app.helio.data.Portrait
import app.helio.data.ProfilePictures

internal val LocalPicture = compositionLocalOf { Picture() }
internal val LocalOpenProfile = compositionLocalOf<() -> Unit> { {} }

@Composable
private fun PortraitImage(size: Dp, picture: Picture = LocalPicture.current) {
    Box(Modifier.size(size).clip(CircleShape)
        .background(Brush.linearGradient(listOf(C.Teal, C.Track, C.Blue))).padding(1.5.dp)
        .clip(CircleShape).background(C.Bg).padding(1.dp).clip(CircleShape)) {
        Crossfade(picture.photo to picture.preset, animationSpec = tween(if (LocalMotion.current) 220 else 0),
            label = "Profile photo") { (photo, preset) ->
            if (photo != null) Image(photo.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Image(painterResource(preset.drawable), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
internal fun ProfileButton() {
    Box(Modifier.size(48.dp).clip(CircleShape)
        .clickable(role = Role.Button, onClick = LocalOpenProfile.current)
        .semantics { contentDescription = "Open profile and settings" },
        contentAlignment = Alignment.Center) {
        PortraitImage(40.dp)
    }
}

@Composable
internal fun ProfileLinks(onAccount: () -> Unit, onSettings: () -> Unit) {
    AeonCard(tint = C.Teal, padding = Space.l) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onAccount)
            .padding(vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
            PortraitImage(64.dp)
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f)) {
                Text("Account", style = T.headline, color = C.Text)
                Text("Photo, profile and sleep goal", style = T.caption, color = C.TextSoft)
            }
            Text("Edit", style = T.bodyStrong, color = C.Teal)
        }
        Spacer(Modifier.height(Space.s))
        Hairline()
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onSettings)
            .padding(top = Space.m, bottom = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("App settings", style = T.headline, color = C.Text)
                Text("Movement diagnostics, build and error log", style = T.caption, color = C.TextSoft)
            }
            Spacer(Modifier.width(Space.s))
            Text("Open", style = T.bodyStrong, color = C.Teal)
        }
    }
}

@Composable
internal fun PicturePicker(pictures: ProfilePictures) {
    val picture = LocalPicture.current
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) pictures.choose(uri)
    }
    val pick: () -> Unit = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    AeonCard(tint = C.Teal, padding = Space.l) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clip(CircleShape).clickable(enabled = !picture.busy, role = Role.Button, onClick = pick)
                .semantics { contentDescription = "Choose a profile photo" }) {
                PortraitImage(82.dp)
            }
            Spacer(Modifier.width(Space.l))
            Column(Modifier.weight(1f)) {
                Text("Profile photo", style = T.headline, color = C.Text)
                Spacer(Modifier.height(Space.s))
                GlassButton(if (picture.busy) "Loading…" else "Choose photo", pick, primary = false, enabled = !picture.busy)
            }
        }
        Spacer(Modifier.height(Space.l))
        Label("Illustrations")
        Spacer(Modifier.height(Space.s))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.SpaceBetween) {
            Portrait.entries.forEach { preset ->
                val selected = picture.photo == null && picture.preset == preset
                Box(Modifier.size(54.dp).clip(CircleShape)
                    .selectable(selected, enabled = !picture.busy, role = Role.RadioButton) { pictures.select(preset) }
                    .semantics { contentDescription = preset.name }
                    .then(if (selected) Modifier.border(2.dp, C.Teal, CircleShape) else Modifier)
                    .padding(5.dp)) {
                    Image(painterResource(preset.drawable), null, Modifier.fillMaxSize().clip(CircleShape),
                        contentScale = ContentScale.Crop)
                }
            }
        }
        Spacer(Modifier.height(Space.m))
        Text(if (picture.error) "Couldn’t load the picture. Choose another photo or illustration."
            else if (picture.photo != null) "Choosing an illustration removes Aeon’s copy of your photo."
            else "Changes save automatically on this device.", style = T.caption,
            color = if (picture.error) C.Amber else C.TextSoft)
    }
}
