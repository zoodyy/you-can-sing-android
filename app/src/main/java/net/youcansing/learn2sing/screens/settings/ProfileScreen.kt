package net.youcansing.learn2sing.screens.settings

import net.youcansing.learn2sing.model.limited
import net.youcansing.learn2sing.model.TextLimit
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.community.UsernameClaimResult
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.profile.AccountBlock
import net.youcansing.learn2sing.profile.BlockedUsers
import net.youcansing.learn2sing.profile.ProfilePictureAlignment
import net.youcansing.learn2sing.profile.ProfilePictureStore
import net.youcansing.learn2sing.profile.ProfileSync
import net.youcansing.learn2sing.profile.UserProfile
import net.youcansing.learn2sing.screens.community.ProfileAvatar
import net.youcansing.learn2sing.ui.FormRow
import net.youcansing.learn2sing.ui.LabelRow
import net.youcansing.learn2sing.ui.SectionFooter
import net.youcansing.learn2sing.ui.TextFieldRow
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.ToggleRow
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette

@Composable
fun BlockedUsersScreen() = ProfileScreen()

@Composable
fun ProfileScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf(UserProfile.load()) }
    var typedUsername by remember { mutableStateOf(profile.username) }
    var typedDescription by remember { mutableStateOf(profile.profileDescription ?: "") }
    var joinDatePublic by remember { mutableStateOf(profile.joinDatePublic ?: false) }
    var refused by remember { mutableStateOf<Pair<String, String>?>(null) }
    var claiming by remember { mutableStateOf<String?>(null) }
    var preparing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var adjusting by remember { mutableStateOf(false) }
    val blockedUntil = AccountBlock.blockedUntil

    fun save(edit: (UserProfile) -> UserProfile) {
        if (AccountBlock.isBlocked) return
        edit(UserProfile.load()).save()
        profile = edit(profile)
        ProfileSync.scheduleUpload()
        CommunitySync.scheduleUpload()
    }

    fun commitUsername() {
        if (AccountBlock.isBlocked) return
        val name = typedUsername
        if (name == profile.username) { refused = null; return }
        if (name == claiming || name == refused?.first) return
        claiming = name
        scope.launch {
            val result = CommunitySync.claimUsername(name)
            if (claiming != name) return@launch
            claiming = null
            when (result) {
                is UsernameClaimResult.Accepted, is UsernameClaimResult.Failed -> {
                    refused = null
                    save { it.copy(username = name) }
                }
                is UsernameClaimResult.Taken -> refused = name to result.name
                is UsernameClaimResult.Blocked -> refused = null
            }
        }
    }

    fun commitDescription() {
        if (AccountBlock.isBlocked) return
        if (typedDescription == (profile.profileDescription ?: "")) return
        val text = typedDescription
        save { it.copy(profileDescription = text) }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        failed = false
        preparing = true
        scope.launch {
            val data = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            val used = data != null && ProfilePictureStore.setPicture(data)
            preparing = false
            failed = !used
        }
    }

    LaunchedEffect(Unit) {
        profile.save()
        ProfilePictureStore.restoreIfNeeded()
    }
    LaunchedEffect(blockedUntil) {
        val stored = UserProfile.load()
        profile = stored
        typedUsername = stored.username
        typedDescription = stored.profileDescription ?: ""
        joinDatePublic = stored.joinDatePublic ?: false
        refused = null
    }
    DisposableEffect(Unit) { onDispose { commitUsername(); commitDescription() } }

    val hasUsername = profile.username.isNotEmpty()
    SettingsForm(SettingsScreenID.Profile) {
        if (AccountBlock.isBlocked) {
            section(L("Account Blocked")) {
                row {
                    var now by remember { mutableStateOf(System.currentTimeMillis() / 1000.0) }
                    LaunchedEffect(Unit) { while (true) { delay(60_000); now = System.currentTimeMillis() / 1000.0 } }
                    FormRow(help = L("How long your account stays blocked. When the block ends, you can choose a username and set up your profile again.")) {
                        Icon(Icons.Filled.Block, null, tint = palette.destructive)
                        Text(AccountBlock.message(now), style = TextStyles.body, color = palette.label, modifier = Modifier.weight(1f))
                    }
                }
            }
        } else {
            if (hasUsername) {
                section(L("Profile Picture"), key = "profile.picture",
                    footerContent = { if (failed) Text(L("That photo could not be used."), style = TextStyles.footnote, color = palette.destructive,
                        modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp)) }) {
                    row("profile.picture") {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(Modifier.weight(1f)) {
                                PictureButton(if (ProfilePictureStore.thumb == null) L("Choose Photo") else L("Change Photo"), Icons.Filled.Photo,
                                    if (preparing) palette.secondaryLabel else palette.accent, !preparing,
                                    L("Picks a picture from your photos to show on your public profile.")) {
                                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                                if (ProfilePictureStore.thumb != null) {
                                    HorizontalDivider(color = palette.separator)
                                    PictureButton(L("Adjust Picture"), Icons.Filled.Crop, palette.accent, true,
                                        L("Drag and pinch to choose what shows in the circle.")) {
                                        ProfilePictureStore.loadFull()
                                        if (ProfilePictureStore.full != null) adjusting = true
                                    }
                                    HorizontalDivider(color = palette.separator)
                                    PictureButton(L("Remove Photo"), Icons.Filled.Delete, palette.destructive, true,
                                        L("Takes your picture off your profile. The photo stays in your photo library.")) {
                                        ProfilePictureStore.removePicture()
                                    }
                                }
                            }
                            Box(contentAlignment = Alignment.Center) {
                                ProfileAvatar(ProfilePictureStore.thumb, 110.dp, Modifier
                                    .padding(vertical = 8.dp)
                                    .clickable(enabled = ProfilePictureStore.thumb != null) {
                                        ProfilePictureStore.loadFull()
                                        if (ProfilePictureStore.full != null) adjusting = true
                                    }
                                    .explain(L("How your picture looks to everyone else. Tap it to move and zoom it.")))
                                if (preparing) CircularProgressIndicator(Modifier.size(40.dp))
                            }
                        }
                    }
                }
            }
            section(L("Username"), footerContent = {
                val r = refused
                when {
                    r != null && r.first == typedUsername -> Text(L("Username “%s” is not available", r.second), style = TextStyles.footnote,
                        color = palette.destructive, modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp))
                    !hasUsername -> SectionFooter(L("Pick a username to set up your public profile. Your picture, description and join date follow once a name has been accepted."))
                }
            }) {
                row("profile.username") {
                    TextFieldRow(typedUsername, { typedUsername = it.limited(TextLimit.username) }, L("Enter a username"), help = SettingsCatalog.help("profile.username"),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { commitUsername() }),
                        modifier = Modifier.onFocusChanged { if (!it.isFocused) commitUsername() })
                }
            }
            if (hasUsername) {
                section(L("Profile Description")) {
                    row("profile.description") {
                        TextFieldRow(typedDescription, { typedDescription = it.limited(TextLimit.profileDescription) }, L("Write something about yourself"), singleLine = false,
                            minLines = 3, help = SettingsCatalog.help("profile.description"),
                            modifier = Modifier.onFocusChanged { if (!it.isFocused) commitDescription() })
                    }
                }
                section {
                    row("profile.joinDate") {
                        ToggleRow(L("Make your join date public"), joinDatePublic, {
                            joinDatePublic = it
                            save { p -> p.copy(joinDatePublic = it) }
                        }, help = SettingsCatalog.help("profile.joinDate"))
                    }
                }
            }
        }
        section(L("Blocked Users"), key = "profile.blockedUsers", headerHelp = SettingsCatalog.help("profile.blockedUsers")) {
            val users = BlockedUsers.users
            if (users.isEmpty()) {
                row { LabelRow(L("You haven't blocked anyone."), titleColor = palette.secondaryLabel,
                    help = L("Users you block from a report are listed here, so you can unblock them again.")) }
            }
            users.forEach { user ->
                row(user.id) {
                    FormRow(help = L("A user you blocked. Their exercises and profile are hidden from you until you tap Unblock.")) {
                        Text(user.name.ifEmpty { L("Unknown user") }, style = TextStyles.body, color = palette.label, modifier = Modifier.weight(1f))
                        TextButton(onClick = { BlockedUsers.unblock(user.id) }) { Text(L("Unblock"), color = palette.accent) }
                    }
                }
            }
        }
    }

    if (adjusting) {
        ProfilePictureStore.full?.let { full ->
            ProfilePictureEditor(full, ProfilePictureStore.alignment, onDismiss = { adjusting = false }) { alignment ->
                scope.launch { ProfilePictureStore.setAlignment(alignment) }
            }
        }
    }
}

@Composable
private fun PictureButton(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, enabled: Boolean,
                          help: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = enabled, onClick = onClick).explain(help),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Text(title, style = TextStyles.body, color = color, maxLines = 1)
    }
}

/** Drag and pinch the picture to choose what shows in the circle. */
@Composable
fun ProfilePictureEditor(image: ImageBitmap, alignment: ProfilePictureAlignment, onDismiss: () -> Unit, onSave: (ProfilePictureAlignment) -> Unit) {
    val aspect = if (image.height > 0) image.width.toDouble() / image.height else 1.0
    var settled by remember { mutableStateOf(alignment.clamped(aspect)) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Row(Modifier.fillMaxWidth().padding(top = 36.dp, start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text(L("Cancel"), color = palette.accent) }
                Text(L("Adjust Picture"), style = TextStyles.headline, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                TextButton(onClick = { onSave(settled.clamped(aspect)); onDismiss() }) { Text(L("Done"), color = palette.accent) }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth - 48.dp, maxHeight - 120.dp, 340.dp)
                val sidePx = with(LocalDensity.current) { side.toPx() }
                Box(
                    Modifier
                        .size(side)
                        .clip(CircleShape)
                        .border(2.dp, Color.White.copy(alpha = 0.9f), CircleShape)
                        .pointerInput(aspect, sidePx) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                settled = settled.copy(
                                    scale = settled.scale * zoom,
                                    offsetX = settled.offsetX + pan.x / sidePx,
                                    offsetY = settled.offsetY + pan.y / sidePx,
                                ).clamped(aspect)
                            }
                        }
                ) {
                    Image(image, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = settled.scale.toFloat()
                            scaleY = settled.scale.toFloat()
                            translationX = (settled.offsetX * sidePx).toFloat()
                            translationY = (settled.offsetY * sidePx).toFloat()
                        })
                }
                Text(L("Drag and pinch to choose what shows in the circle."), style = TextStyles.footnote,
                    color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 32.dp, vertical = 24.dp))
            }
        }
    }
}
