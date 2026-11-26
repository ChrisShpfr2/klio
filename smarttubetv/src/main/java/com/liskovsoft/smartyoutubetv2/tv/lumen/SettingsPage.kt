package com.liskovsoft.smartyoutubetv2.tv.lumen

import kotlinx.coroutines.launch

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The sections of Settings, as tabs on its left. */
private enum class Section(val label: String) {
    DESIGN("Design & mood"), LOOK("Look"), CARDS("Cards"), HOME("Home screen"), ROWS("Home rows"), SHOWN("What's shown"), NAV("Navigation"),
    PLAYER("Player"), TV("Whole TV"), SEARCH("Search & voice"),
    ACCOUNT("Profiles"), SMARTTUBE("All SmartTube settings"), ABOUT("About & reset"),
}

/**
 * Settings, built to make Lumen fully yours (as Prism's settings do): the design, every color, size, shape and motion,
 * what the cards show, Home's rows and their order, the sidebar, the player, search and voice, then every one of
 * SmartTube's own settings pages. Everything changes at once and is kept.
 */
@Composable
fun SettingsPage() {
    val t = LocalLumen.current
    var section by remember { mutableStateOf(Section.DESIGN) }
    val current = remember { androidx.compose.ui.focus.FocusRequester() }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Settings", "Make Klio yours — changes show right away")
        Row(Modifier.fillMaxSize().padding(start = 40.dp, end = 32.dp)) {
            // Section tabs.
            // Section tabs: landing on one shows it; coming back from the right lands on the one you were in.
            val fm = androidx.compose.ui.platform.LocalFocusManager.current
            LazyColumn(Modifier.width(230.dp).fillMaxHeight().loopFocus(true).menuEnter(current), verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
                items(Section.values().toList()) { sec ->
                    Focusable(
                        (if (sec == section) Modifier.focusRequester(current) else Modifier).fillMaxWidth(),
                        selectOnFocus = sec != section,
                        onClick = { if (sec == section) fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Right) else section = sec },
                    ) { f ->
                        Box(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .background(if (section == sec) t.selectedNavBg else if (f) Color(0x33FFFFFF) else Color.Transparent)
                                .then(if (f) Modifier.border(2.dp, t.focusBrush, RoundedCornerShape(16.dp)) else Modifier)
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                        ) { T(sec.label, 15.sp, if (section == sec) t.selectedNavText else t.text, if (section == sec) FontWeight.SemiBold else FontWeight.Medium) }
                    }
                }
            }
            Spacer(Modifier.width(24.dp))
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 60.dp)) {
                when (section) {
                    Section.DESIGN -> designSection()
                    Section.LOOK -> lookSection()
                    Section.CARDS -> cardsSection()
                    Section.HOME -> homeSection()
                    Section.ROWS -> rowsSection()
                    Section.SHOWN -> shownSection()
                    Section.NAV -> navSection()
                    Section.PLAYER -> playerSection()
                    Section.TV -> tvSection()
                    Section.SEARCH -> searchSection()
                    Section.ACCOUNT -> accountSection()
                    Section.SMARTTUBE -> smartTubeSection()
                    Section.ABOUT -> aboutSection()
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Rows

/**
 * A setting. Rows with values you step through (◀ ▶) change only after OK: OK starts changing (the row lights up),
 * ◀ ▶ change, OK or Back finish. So ◀ on a row you're just passing still goes back to the menu.
 * [onUp]/[onDown] are for rows that move (Home rows).
 */
@Composable
private fun SettingRow(
    title: String, detail: String?, value: String?,
    onLeft: (() -> Unit)? = null, onRight: (() -> Unit)? = null, onUp: (() -> Unit)? = null, onDown: (() -> Unit)? = null,
    editHint: String = "◀ ▶ change · OK done",
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val t = LocalLumen.current
    val editable = onLeft != null || onRight != null || onUp != null || onDown != null
    var editing by remember { mutableStateOf(false) }
    if (editing) androidx.compose.runtime.DisposableEffect(Unit) {
        val back: () -> Boolean = { editing = false; true }
        BackStack.push(back)
        onDispose { BackStack.remove(back) }
    }
    Focusable(
        Modifier.fillMaxWidth()
            .onFocusChanged { if (!it.isFocused && editing) editing = false }
            .onPreviewKeyEvent { k ->
                val e = k.nativeKeyEvent
                if (!editing) return@onPreviewKeyEvent false
                if (e.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent when (e.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> true
                    KeyEvent.KEYCODE_DPAD_UP -> onUp != null
                    KeyEvent.KEYCODE_DPAD_DOWN -> onDown != null
                    else -> false
                }
                when (e.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> { onLeft?.invoke(); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { onRight?.invoke(); true }
                    KeyEvent.KEYCODE_DPAD_UP -> if (onUp != null) { onUp(); true } else { editing = false; false }
                    KeyEvent.KEYCODE_DPAD_DOWN -> if (onDown != null) { onDown(); true } else { editing = false; false }
                    else -> false
                }
            },
        onClick = { if (editable && onClick == null) editing = !editing else onClick?.invoke() },
    ) { f ->
        val shape = RoundedCornerShape(16.dp)
        Row(
            Modifier.fillMaxWidth().clip(shape)
                .background(if (editing) t.accent.copy(alpha = 0.28f) else if (f) Color(0x38FFFFFF) else Color(0x14FFFFFF))
                .then(if (f) Modifier.border(if (editing) 3.dp else 2.dp, t.focusBrush, shape) else Modifier).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                T(title, 16.sp, t.text, FontWeight.Medium)
                if (editing) T(editHint, 12.sp, t.text, FontWeight.SemiBold)
                else if (detail != null) T(detail, 12.sp, t.textDim, maxLines = 2)
                else if (f && editable && onClick == null) T("OK to change", 12.sp, t.textDim)
            }
            if (value != null) {
                if (editing && onLeft != null) T("‹  ", 20.sp, t.text, FontWeight.Bold)
                T(value, 15.sp, if (f) t.text else t.textDim, FontWeight.SemiBold)
                if (editing && onRight != null) T("  ›", 20.sp, t.text, FontWeight.Bold)
            }
            trailing?.invoke()
        }
    }
}

@Composable
private fun <E : Choice> ChoiceRow(title: String, detail: String?, values: Array<E>, current: E, onPick: (E) -> Unit) {
    val i = values.indexOf(current)
    SettingRow(
        title, detail, current.label,
        onLeft = { onPick(values[(i - 1 + values.size) % values.size]) },
        onRight = { onPick(values[(i + 1) % values.size]) },
    )
}

@Composable
private fun SwitchRow(title: String, detail: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    val t = LocalLumen.current
    SettingRow(title, detail, null, onClick = { onChange(!on) }) {
        Box(Modifier.width(52.dp).height(30.dp).clip(CircleShape).background(if (on) t.accent else Color(0x44FFFFFF)), contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.padding(3.dp).size(24.dp).clip(CircleShape).background(Color.White))
        }
    }
}

@Composable
private fun StepRow(title: String, detail: String?, value: Float, range: ClosedFloatingPointRange<Float>, step: Float, label: (Float) -> String, onChange: (Float) -> Unit) {
    val t = LocalLumen.current
    SettingRow(
        title, detail, label(value),
        onLeft = { onChange((value - step).coerceIn(range)) }, onRight = { onChange((value + step).coerceIn(range)) },
    ) {
        Spacer(Modifier.width(14.dp))
        Box(Modifier.width(120.dp).height(6.dp).clip(CircleShape).background(Color(0x33FFFFFF))) {
            Box(Modifier.fillMaxWidth(((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)).height(6.dp).background(Brush.horizontalGradient(listOf(t.accent, t.accent2))))
        }
    }
}

/** Text: a normal row until OK; then a field (with the TV's keyboard) until Done or Back. */
@Composable
private fun TextRow(title: String, detail: String?, value: String, hint: String, onChange: (String) -> Unit) {
    val t = LocalLumen.current
    var editing by remember { mutableStateOf(false) }
    val row = remember { androidx.compose.ui.focus.FocusRequester() }
    val field = remember { androidx.compose.ui.focus.FocusRequester() }
    if (!editing) {
        Box(Modifier.focusRequester(row)) { SettingRow(title, detail, value.ifEmpty { hint }, onClick = { editing = true }) }
        return
    }
    var text by remember { mutableStateOf(value) }
    fun done() { onChange(text.trim()); editing = false }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val back: () -> Boolean = { done(); true }
        BackStack.push(back)
        onDispose { BackStack.remove(back) }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { field.requestFocus() } }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { } }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(t.accent.copy(alpha = 0.28f))
            .border(3.dp, t.focusBrush, RoundedCornerShape(16.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        T(title, 16.sp, t.text, FontWeight.Medium)
        T("Type, then Done (or Back)", 12.sp, t.text, FontWeight.SemiBold)
        Box(Modifier.padding(top = 6.dp)) {
            if (text.isEmpty()) T(hint, 15.sp, t.textDim)
            BasicTextField(
                text, { text = it }, singleLine = true, textStyle = TextStyle(color = t.text, fontSize = 15.sp), cursorBrush = SolidColor(t.accent),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { done() }),
                modifier = Modifier.fillMaxWidth().focusRequester(field)
                    .onPreviewKeyEvent { k -> if (k.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN || k.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP) { if (k.nativeKeyEvent.action == KeyEvent.ACTION_UP) done(); true } else false },
            )
        }
    }
}

@Composable
private fun Heading(text: String) {
    T(text, 13.sp, LocalLumen.current.textDim, FontWeight.Bold, modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 4.dp))
}

// ---------------------------------------------------------------- Sections

private fun LazyListScope.designSection() {
    item {
        val s = LocalState.current
        val ctx = LocalContext.current
        Column {
            Heading("LAYOUT")
            LazyRow(contentPadding = PaddingValues(vertical = 14.dp, horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                itemsIndexed(Design.values().toList()) { i, d ->
                    GrowFromLeft(i == 0) {
                        DesignCard(d, s.design == d) {
                            // The new design draws everything again: focus comes back to this card (not the menu).
                            DesignFocus.pending = d
                            LumenPrefs.setDesign(ctx, d); s.design = d; if (d == Design.CLASSIC) (ctx as? LumenActivity)?.recreate()
                        }
                    }
                }
            }
            T("Each design has its own layout and logic: Glass Hero (sidebar, hero, Side Peek), Cinematic (top tabs, rotating hero), Neon Live (live first), Orbit (top shelf and floating tabs), Studio (sections and a preview), Gallery (no rows), Mosaic (categories on the left, big and small tiles), Spotlight (full-screen picture, one shelf). Classic is SmartTube's own.", 13.sp, LocalLumen.current.textDim, maxLines = 3, modifier = Modifier.padding(6.dp))
            val c = LocalConfig.current
            // Every design can show Home as rows or as one gallery; remembered per design.
            if (s.design != Design.CLASSIC) ChoiceRow("Home as", "For ${s.design.label}: rows you scroll sideways, or one tile gallery with categories on top", HomeView.values(), c.homeView(s.design)) { c.setHomeView(s.design, it) }
            Heading("MOOD — A WHOLE PALETTE OVER ANY DESIGN")
            var editing by remember { mutableStateOf<CustomMood?>(null) }
            // After Save / Cancel focus goes back to "Create your own" (the editor it was in is gone).
            val newCard = remember { androidx.compose.ui.focus.FocusRequester() }
            val own = c.moods()
            LazyRow(contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(Mood.values().toList()) { m -> MoodCard(m, c.mood == m && c.customMood.isBlank()) { c.mood = m; c.customMood = ""; c.save() } }
                items(own, key = { it.id }) { m -> OwnMoodCard(m, c.customMood == m.id) { c.customMood = m.id; c.save() } }
                item(key = "new") { NewMoodCard(Modifier.focusRequester(newCard)) { editing = CustomMood("m" + System.currentTimeMillis(), "My mood ${own.size + 1}", 0xFF0B0A14, 0xFFFF2D4B, 0xFFFF8A3D).also { c.previewMood = it } } }
            }
            // Your mood in use: edit or delete it.
            val inUse = own.firstOrNull { it.id == c.customMood }
            if (inUse != null && editing == null) Row(Modifier.padding(start = 4.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Edit “${inUse.name}”", false, icon = LumenIcons.Settings) { editing = inUse; c.previewMood = inUse }
                Pill("Delete “${inUse.name}”", false) { c.deleteMood(inUse.id) }
            }
            editing?.let { m ->
                MoodEditor(m, onChange = { editing = it; c.previewMood = it },
                    onSave = { runCatching { newCard.requestFocus() }; c.saveMood(it); c.previewMood = null; editing = null },
                    onCancel = { runCatching { newCard.requestFocus() }; c.previewMood = null; editing = null })
            }
        }
    }
}

/** A mood you made, as its card. */
@Composable
private fun OwnMoodCard(m: CustomMood, selected: Boolean, onClick: () -> Unit) {
    val t = LocalLumen.current
    val th = customTheme(t, m)
    Focusable(onClick = onClick) { f ->
        Column(
            Modifier.width(190.dp).focusLook(f, 18.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(th.backdrop))
                .border(if (selected || f) 3.dp else 1.dp, if (f) SolidColor(Color.White) else if (selected) SolidColor(th.accent) else SolidColor(t.glassBorder), RoundedCornerShape(18.dp))
                .padding(14.dp),
        ) {
            Row {
                Box(Modifier.size(22.dp).clip(CircleShape).background(th.accent)); Spacer(Modifier.width(6.dp))
                Box(Modifier.size(22.dp).clip(CircleShape).background(th.accent2))
            }
            Spacer(Modifier.height(18.dp))
            T(m.name, 16.sp, Color.White, FontWeight.SemiBold, maxLines = 1)
            T("Your mood", 11.sp, Color(0xCCFFFFFF))
            if (selected) T("✓ In use", 12.sp, Color.White, FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun NewMoodCard(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = LocalLumen.current
    Focusable(modifier, onClick = onClick) { f ->
        Column(
            Modifier.width(190.dp).height(118.dp).focusLook(f, 18.dp).clip(RoundedCornerShape(18.dp)).background(if (f) Color(0x40FFFFFF) else Color(0x1AFFFFFF))
                .border(if (f) 3.dp else 1.dp, if (f) SolidColor(Color.White) else SolidColor(t.glassBorder), RoundedCornerShape(18.dp)).padding(14.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(LumenIcons.Plus, 28.dp, Color.White)
            Spacer(Modifier.height(8.dp))
            T("Create your own", 15.sp, Color.White, FontWeight.SemiBold)
        }
    }
}

private val MOOD_BACKGROUNDS = listOf(
    0xFF0B0A14, 0xFF000000, 0xFF101010, 0xFF0A0708, 0xFF1C0F14, 0xFF14101C, 0xFF04101A, 0xFF0E141B,
    0xFF0A1416, 0xFF07110C, 0xFF120A0A, 0xFF1A1206,
)
private val MOOD_COLORS = listOf(
    0xFFFF2D4B, 0xFFFF8A3D, 0xFFFFC542, 0xFFF5E663, 0xFFB8F36B, 0xFF5BE38C, 0xFF2BD9B0, 0xFF22E1FF,
    0xFF5AC8FA, 0xFF4D7CFF, 0xFF7B6CFF, 0xFFB69CFF, 0xFFFF7EB3, 0xFFFF3DCB, 0xFFFFFFFF, 0xFF9E9E9E,
)

/** Making a mood: name, background and two colors from swatches; the whole app shows it while you choose. */
@Composable
private fun MoodEditor(m: CustomMood, onChange: (CustomMood) -> Unit, onSave: (CustomMood) -> Unit, onCancel: () -> Unit) {
    val t = LocalLumen.current
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(m.id) { kotlinx.coroutines.delay(100); runCatching { first.requestFocus() } }
    // Back, or leaving Settings, drops the unsaved mood (the app goes back to the mood in use).
    val cfg = LocalConfig.current
    val latestCancel = androidx.compose.runtime.rememberUpdatedState(onCancel)
    androidx.compose.runtime.DisposableEffect(Unit) {
        val back = { latestCancel.value(); true }
        BackStack.push(back)
        onDispose { BackStack.remove(back); cfg.previewMood = null }
    }
    Column(
        Modifier.padding(4.dp).clip(RoundedCornerShape(22.dp)).background(t.surface).border(1.dp, t.glassBorder, RoundedCornerShape(22.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        T("Your mood — the whole app shows it while you choose", 15.sp, t.text, FontWeight.SemiBold)
        TextRow("Name", null, m.name, "My mood") { onChange(m.copy(name = it.ifBlank { "My mood" })) }
        SwatchLine("Background", MOOD_BACKGROUNDS, m.bg, first) { onChange(m.copy(bg = it)) }
        SwatchLine("Main color", MOOD_COLORS, m.a1) { onChange(m.copy(a1 = it)) }
        SwatchLine("Second color", MOOD_COLORS, m.a2) { onChange(m.copy(a2 = it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Save and use", true, icon = LumenIcons.Plus) { onSave(m) }
            Pill("Cancel", false) { onCancel() }
        }
    }
}

@Composable
private fun SwatchLine(title: String, colors: List<Long>, current: Long, first: androidx.compose.ui.focus.FocusRequester? = null, pick: (Long) -> Unit) {
    val t = LocalLumen.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        T(title, 14.sp, t.textDim, FontWeight.SemiBold, modifier = Modifier.width(120.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)) {
            items(colors) { col ->
                val sel = col == current
                Focusable(if (sel && first != null) Modifier.focusRequester(first) else Modifier, onClick = { pick(col) }) { f ->
                    Box(
                        Modifier.size(if (f) 38.dp else 32.dp).clip(CircleShape).background(Color(col))
                            .border(if (sel || f) 3.dp else 1.dp, if (f) SolidColor(Color.White) else if (sel) SolidColor(t.accent) else SolidColor(Color(0x55FFFFFF)), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { if (sel) T("✓", 14.sp, if (col == 0xFFFFFFFF || col == 0xFFF5E663) Color.Black else Color.White, FontWeight.Bold) }
                }
            }
        }
    }
}

/** A mood: its backdrop as a gradient with its two accents, the name and a line about it. */
@Composable
private fun MoodCard(m: Mood, selected: Boolean, onClick: () -> Unit) {
    val t = LocalLumen.current
    val back = if (m == Mood.DESIGN) t.backdrop else m.backdrop.map { Color(it) }
    val a1 = if (m == Mood.DESIGN) t.accent else Color(m.a1)
    val a2 = if (m == Mood.DESIGN) t.accent2 else Color(m.a2)
    Focusable(onClick = onClick) { f ->
        Column(
            Modifier.width(190.dp).focusLook(f, 18.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(back))
                .border(if (selected || f) 3.dp else 1.dp, if (f) SolidColor(Color.White) else if (selected) SolidColor(a1) else SolidColor(t.glassBorder), RoundedCornerShape(18.dp))
                .padding(14.dp),
        ) {
            Row {
                Box(Modifier.size(22.dp).clip(CircleShape).background(a1)); Spacer(Modifier.width(6.dp))
                Box(Modifier.size(22.dp).clip(CircleShape).background(a2))
            }
            Spacer(Modifier.height(18.dp))
            T(m.label, 16.sp, Color.White, FontWeight.SemiBold)
            T(m.detail, 11.sp, Color(0xCCFFFFFF), maxLines = 2)
            if (selected) T("✓ In use", 12.sp, Color.White, FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

private fun LazyListScope.lookSection() {
    item {
        val c = LocalConfig.current
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Heading("COLOR")
            ChoiceRow("Accent color", "Buttons, focus rings, progress bars", Accent.values(), c.accent) { c.accent = it; c.save() }
            ChoiceRow("Background", "Behind every page", BackgroundStyle.values(), c.background) { c.background = it; c.save() }
            StepRow("Background dim", "How much pages darken the picture behind them", c.backgroundDim, 0f..1f, 0.1f, { "${(it * 100).toInt()}%" }) { c.backgroundDim = it; c.save() }
            Heading("SIZE & SHAPE")
            ChoiceRow("Text size", null, TextSize.values(), c.textSize) { c.textSize = it; c.save() }
            ChoiceRow("Corners", "Cards, buttons and panels", Corners.values(), c.corners) { c.corners = it; c.save() }
            Heading("FOCUS & MOTION")
            ChoiceRow("Focus effect", "How the selected card is marked", FocusStyle.values(), c.focusStyle) { c.focusStyle = it; c.save() }
            ChoiceRow("Focus grow", "How much the selected card grows", FocusGrow.values(), c.focusGrow) { c.focusGrow = it; c.save() }
            SwitchRow("Animations", "Fades, slides and the moving hero", c.animations) { c.animations = it; c.save() }
            SwitchRow("Clock", "The time in the top bar", c.showClock) { c.showClock = it; c.save() }
        }
    }
}

private fun LazyListScope.cardsSection() {
    item {
        val c = LocalConfig.current
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Heading("ON THE THUMBNAIL")
            SwitchRow("Views", null, c.cardViews) { c.cardViews = it; c.save() }
            SwitchRow("Likes", "From Return YouTube Dislike", c.cardLikes) { c.cardLikes = it; c.save() }
            SwitchRow("Dislikes", "From Return YouTube Dislike", c.cardDislikes) { c.cardDislikes = it; c.save() }
            SwitchRow("Length", null, c.cardDuration) { c.cardDuration = it; c.save() }
            SwitchRow("Watched bar", "How much you've seen", c.cardProgress) { c.cardProgress = it; c.save() }
            Heading("CARDS")
            ChoiceRow("Card size", null, CardSize.values(), c.cardSize) { c.cardSize = it; c.save() }
            ChoiceRow("Title", "Where a card's title goes", TitlePlace.values(), c.titlePlace) { c.titlePlace = it; c.save() }
            SwitchRow("Channel and age", "Under the title", c.cardChannel) { c.cardChannel = it; c.save() }
            SwitchRow("Square Shorts", "Off: tall Shorts cards", c.shortsSquare) { c.shortsSquare = it; c.save() }
        }
    }
}

private fun LazyListScope.homeSection() {
    item {
        val c = LocalConfig.current
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Heading("RECOMMENDATIONS")
            ChoiceRow("For You is made by", "Klio: YouTube's picks re-ranked with your history, channels you watch, fresh uploads, variety — and nothing you've seen", RecsMode.values(), c.recs) { c.recs = it; c.save() }
            ChoiceRow("Refresh the feeds", "New videos load by themselves (live streams every few minutes), only while you're not pressing keys", AutoRefresh.values(), c.autoRefresh) { c.autoRefresh = it; c.save() }
            Heading("TOPICS ON HOME — in rows and in the gallery")
            Topic.values().forEach { tp ->
                SwitchRow("Show ${tp.label}", "Off: ${tp.label.lowercase()} videos stay off Home (Explore's own category, search and subscriptions still show them)", c.topicOn(tp)) { on ->
                    val off = c.hiddenTopics.split(',').filter { it.isNotBlank() }.toMutableSet()
                    if (on) off.remove(tp.name) else off += tp.name
                    c.hiddenTopics = off.joinToString(","); c.save()
                }
            }
            Heading("HERO (THE TOP OF HOME)")
            SwitchRow("Show the hero", "Off: Home starts with the rows", c.heroOn) { c.heroOn = it; c.save() }
            ChoiceRow("Hero size", null, HeroSize.values(), c.heroSize) { c.heroSize = it; c.save() }
            ChoiceRow("Hero shows", "What the top of Home is made of", HeroSource.values(), c.heroSource) { c.heroSource = it; c.save() }
            ChoiceRow("Rotating hero", "Cinematic's hero changes by itself", HeroSpeed.values(), c.heroSpeed) { c.heroSpeed = it; c.save() }
            SwitchRow("Views, likes and dislikes in the hero", null, c.heroStats) { c.heroStats = it; c.save() }
            SwitchRow("Play now button", "Cinematic", c.heroPlayButton) { c.heroPlayButton = it; c.save() }
            SwitchRow("Picture follows the selection", "The background shows the video you're on", c.heroFollowsFocus) { c.heroFollowsFocus = it; c.save() }
            Heading("GREETING")
            SwitchRow("Greeting", "Good morning… at the top of Home", c.greeting) { c.greeting = it; c.save() }
            TextRow("Your name", "For the greeting (empty: your account's)", c.name, "Your name") { c.name = it; c.save() }
            Heading("ROWS")
            SwitchRow("Row titles", null, c.rowTitles) { c.rowTitles = it; c.save() }
            ChoiceRow("Videos per row", null, RowLength.values(), c.rowLength) { c.rowLength = it; c.save() }
            ChoiceRow("Space between rows", null, RowSpacing.values(), c.rowSpacing) { c.rowSpacing = it; c.save() }
            SwitchRow("See all buttons", null, c.seeAllButtons) { c.seeAllButtons = it; c.save() }
            Heading("TOP BAR")
            SwitchRow("Search button", null, c.topSearch) { c.topSearch = it; c.save() }
            SwitchRow("Notifications button", null, c.topBell) { c.topBell = it; c.save() }
            SwitchRow("Account picture", null, c.topAvatar) { c.topAvatar = it; c.save() }
            SwitchRow("Clock", null, c.showClock) { c.showClock = it; c.save() }
        }
    }
}

private fun LazyListScope.rowsSection() {
    item {
        val c = LocalConfig.current
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Heading("HOME'S ROWS — OK on a row, then ▲ ▼ moves it, ◀ ▶ shows or hides it")
            val order = c.rowsInOrder()
            order.forEachIndexed { i, r ->
                androidx.compose.runtime.key(r) {
                    fun move(to: Int) {
                        if (to !in order.indices) return
                        val m = order.toMutableList(); m.add(to, m.removeAt(i))
                        c.homeRows = m.joinToString(",") { it.name }; c.save()
                    }
                    fun toggle() {
                        val hidden = c.hiddenRows.split(',').filter { it.isNotBlank() }.toMutableSet()
                        if (!hidden.remove(r.name)) hidden += r.name
                        c.hiddenRows = hidden.joinToString(","); c.save()
                    }
                    SettingRow(
                        "${i + 1}. ${r.label}", null, if (c.rowOn(r)) "Shown" else "Hidden",
                        onLeft = ::toggle, onRight = ::toggle, onUp = { move(i - 1) }, onDown = { move(i + 1) },
                        editHint = "▲ ▼ move · ◀ ▶ show / hide · OK done",
                    )
                }
            }
            SettingRow("Reset the rows", "Back to the original order", null, onClick = {
                c.homeRows = HomeRowKind.values().joinToString(",") { it.name }; c.hiddenRows = "GAMING,NEWS,SPORTS,HISTORY,PLAYLISTS"; c.save()
            })
        }
    }
}

private fun LazyListScope.shownSection() {
    item {
        val c = LocalConfig.current
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Heading("HIDE FROM HOME AND THE ROWS")
            SwitchRow("Watched videos", "Ones you've seen to the end", c.hideWatched) { c.hideWatched = it; c.save() }
            SwitchRow("Shorts in the rows", "The Shorts page and row stay", c.hideShorts) { c.hideShorts = it; c.save() }
            SwitchRow("Live streams in the rows", "Live pages and Live from your subscriptions stay", c.hideLiveInFeeds) { c.hideLiveInFeeds = it; c.save() }
            SwitchRow("Upcoming premieres", null, c.hideUpcoming) { c.hideUpcoming = it; c.save() }
            ChoiceRow("Short videos", null, MinLength.values(), c.minLength) { c.minLength = it; c.save() }
            TextRow("Blocked words", "Hides videos whose title or channel has one (comma between words)", c.blockedWords, "e.g. reaction, prank") { c.blockedWords = it; c.save() }
            Heading("PICTURES & SPEED")
            SwitchRow("HD pictures", "Sharp hero pictures (off: faster on slow TVs)", c.hdPictures) { c.hdPictures = it; c.save() }
            SwitchRow("Animations", "Fades, slides and the moving hero (off: fastest)", c.animations) { c.animations = it; c.save() }
        }
    }
}

private fun LazyListScope.navSection() {
    item {
        val c = LocalConfig.current
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Heading("START")
            ChoiceRow("Open on", "The page Klio starts on", StartPage.values(), c.startPage) { c.startPage = it; c.save() }
            Heading("MENUS")
            SwitchRow("Switch pages while moving through menus", "The sidebar and top tabs open a page as you land on it (off: press OK)", c.menuOnFocus) { c.menuOnFocus = it; c.save() }
            Heading("SIDEBAR")
            SwitchRow("Labels", "Off: icons only (a slimmer sidebar)", c.sidebarLabels) { c.sidebarLabels = it; c.save() }
            Heading("SIDEBAR & TOP BAR — OK on an entry, then ▲ ▼ moves it, ◀ ▶ shows or hides it")
            val order = c.navInOrder()
            order.forEachIndexed { i, n ->
                androidx.compose.runtime.key(n) {
                    fun move(to: Int) {
                        if (to !in order.indices) return
                        val m = order.toMutableList(); m.add(to, m.removeAt(i))
                        c.navOrder = m.joinToString(",") { it.name }; c.save()
                    }
                    // Home and Settings always stay (they can move).
                    val fixed = n == NavKind.HOME || n == NavKind.SETTINGS
                    fun toggle() {
                        if (fixed) return
                        val hidden = c.hiddenNav.split(',').filter { it.isNotBlank() }.toMutableSet()
                        if (!hidden.remove(n.name)) hidden += n.name
                        c.hiddenNav = hidden.joinToString(","); c.save()
                    }
                    SettingRow(
                        "${i + 1}. ${n.label}", null, if (fixed) "Always" else if (c.navOn(n)) "Shown" else "Hidden",
                        onLeft = ::toggle, onRight = ::toggle, onUp = { move(i - 1) }, onDown = { move(i + 1) },
                        editHint = if (fixed) "▲ ▼ move · OK done" else "▲ ▼ move · ◀ ▶ show / hide · OK done",
                    )
                }
            }
            SettingRow("Reset the menu", "Each design's own order, everything shown", null, onClick = { c.navOrder = ""; c.hiddenNav = ""; c.save() })
        }
    }
}

private fun LazyListScope.playerSection() {
    item {
        val c = LocalConfig.current
        val ctx = LocalContext.current
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Heading("SKIP")
            var skip by remember { mutableStateOf(PlayerSkip.step(ctx)) }
            ChoiceRow("⟲ ⟳ skip", "How far the back and forward buttons beside play / pause jump", SkipStep.values(), skip) { skip = it; PlayerSkip.set(ctx, it) }
            Heading("SIDE PEEK")
            SwitchRow("Side Peek", "Up Next beside the video while the controls show", c.sidePeek) { c.sidePeek = it; c.save() }
            StepRow("Up Next length", null, c.upNextCount, 5f..40f, 5f, { "${it.toInt()} videos" }) { c.upNextCount = it; c.save() }
            Heading("EVERYTHING ELSE IN THE PLAYER")
            SettingRow("Player settings", "Quality, speed, subtitles, buttons, SponsorBlock… (SmartTube's)", null, onClick = {
                LumenData.settingItems(ctx).firstOrNull { it.title.contains("Player", true) }?.onClick?.run()
            })
        }
    }
}

/** How the quick settings open in other apps. */
enum class GlobalTrigger(override val label: String, val key: String) : Choice { MENU2("≡ twice", "menu2"), MENU1("≡ once", "menu1"), HOME("Hold Home", "home") }

/** Quick settings in every app (hold Home) and brightness for the whole TV. */
private fun LazyListScope.tvSection() {
    item {
        val ctx = LocalContext.current
        val t = LocalLumen.current
        var tick by remember { mutableStateOf(0) }
        val on = remember(tick) { LumenQuickService.enabled(ctx) }
        val prefs = remember { ctx.getSharedPreferences("lumen_quick", android.content.Context.MODE_PRIVATE) }
        var trig by remember { mutableStateOf(GlobalTrigger.values().firstOrNull { it.key == prefs.getString("global_trigger", "menu2") } ?: GlobalTrigger.MENU2) }
        var everywhere by remember { mutableStateOf(LumenDimmer.everywhere(ctx)) }
        androidx.compose.runtime.LaunchedEffect(Unit) { BtcTicker.load(ctx) }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Heading("QUICK SETTINGS IN EVERY APP")
            val can = remember(tick) { LumenQuickService.canSwitch(ctx) }
            SettingRow(
                "Quick settings everywhere",
                when {
                    on -> "On — press ≡ twice quickly in any app (or your shortcut below). Klio switches it on again if the TV turns it off."
                    can -> "Off — OK turns it on"
                    else -> "Off — this TV needs a one-time step first (see below), then OK turns it on"
                },
                if (on) "On" else "Off",
                onClick = {
                    // With the one-time permission Klio switches the service itself; without it, the setup below.
                    if (can) { LumenQuickService.want(ctx, !on); LumenQuickService.setEnabled(ctx, !on); tick++ }
                    else { LumenQuickService.openSettings(ctx); tick++ }
                },
            )
            ChoiceRow("Opens with", "≡ twice: apps keep their own ≡ (the first press). ≡ once: quickest, but apps no longer get ≡. Hold Home: instead of Fire TV's own menu.", GlobalTrigger.values(), trig) { trig = it; prefs.edit().putString("global_trigger", it.key).apply() }
            T("Fire OS doesn't let apps add to its own quick settings, so Klio adds its own panel over any app: brightness and night tint for the whole TV, volume, play/pause, sleep timer, Klio and Fire TV settings. It runs as an accessibility service: it only watches for its shortcut and uses the arrow keys while the panel is open — nothing is recorded or sent anywhere. One-time setup per TV, from a computer on the same network with adb (Fire OS doesn't let an app do it itself):  ${LumenQuickService.grantCommand(ctx)}. After that this switch turns it on and off, and Klio keeps it on.", 12.sp, t.textDim, maxLines = 8, modifier = Modifier.padding(6.dp))
            Heading("BTC PRICE WINDOW")
            SwitchRow("BTCUSDT.P price", "A small glass window at the top right with Binance's BTC perpetual price, the 24 h change and the last hour — over Klio and every app (with quick settings everywhere on). Also in the quick settings.", BtcTicker.on) { BtcTicker.setOn(ctx, it) }
            ChoiceRow("Shows", "The price and its 24 h change, with or without the last hour as a chart", TickerStyle.values(), BtcTicker.style) { BtcTicker.setStyle(ctx, it) }
            ChoiceRow("Window size", null, TickerSize.values(), BtcTicker.size) { BtcTicker.setSize(ctx, it) }
            StepRow("See-through", "How much of the picture shows through the glass", 1f - BtcTicker.opacity, 0.1f..0.75f, 0.05f, { "${(it * 100).toInt()}%" }) { BtcTicker.setOpacity(ctx, 1f - it) }
            Heading("BRIGHTNESS")
            SwitchRow("Brightness for the whole TV", "The quick settings' brightness and night tint dim every app, not only Klio", everywhere) {
                if (LumenDimmer.setEverywhere(ctx, it)) everywhere = it
            }
        }
    }
}

private fun LazyListScope.searchSection() {
    item {
        val c = LocalConfig.current
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SwitchRow("Live dictation", "Show the words as you speak", c.liveDictation) { c.liveDictation = it; c.save() }
            ChoiceRow("Dictation language", "Empty: the TV's language", DictLang.values(), DictLang.values().firstOrNull { it.tag == c.dictationLanguage } ?: DictLang.AUTO) { c.dictationLanguage = it.tag; c.save() }
            SwitchRow("Suggestions while typing", null, c.suggestions) { c.suggestions = it; c.save() }
            SwitchRow("Leave out what I've watched", "Search results skip videos you've already seen", c.searchHideWatched) { c.searchHideWatched = it; c.save() }
            SettingRow("Clear recent searches", null, null, onClick = { c.recentSearches = ""; c.save() })
            T("On Fire TV: select the search field and hold the voice button on the remote — Fire OS types what you say.", 13.sp, LocalLumen.current.textDim, maxLines = 3, modifier = Modifier.padding(6.dp))
        }
    }
}

enum class DictLang(override val label: String, val tag: String) : Choice {
    AUTO("TV's language", ""), EN("English", "en-US"), DE("Deutsch", "de-DE"), ES("Español", "es-ES"), FR("Français", "fr-FR"),
    IT("Italiano", "it-IT"), PT("Português", "pt-BR"), TR("Türkçe", "tr-TR"), AR("العربية", "ar"), SQ("Shqip", "sq-AL"),
}

private fun LazyListScope.accountSection() {
    item {
        val ctx = LocalContext.current
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val c = LocalConfig.current
            val s = LocalState.current
            SwitchRow("\"Who's watching?\" at start", "Pick your profile when Klio opens, as Netflix does", c.welcomeScreen) { c.welcomeScreen = it; c.save() }
            SettingRow("Switch profile", "Also: OK on your picture at the top right", null, onClick = { s.profilesOpen = true })
            SettingRow(if (LumenData.signedIn) "Accounts" else "Sign in", if (LumenData.signedIn) "Signed in as ${LumenData.accountName ?: "your account"} — switch, add or sign out" else "Get a code to enter at youtube.com/activate", null, onClick = { LumenData.signIn(ctx) })
            SettingRow("Add another Google account", "Each account becomes a profile — sign in with a new code at youtube.com/activate", null, onClick = { LumenData.addAccount(ctx) })
            // Which accounts "Who's watching?" and the switcher offer.
            val accounts = remember(LocalAccountTick.current) { LumenData.accounts }
            if (accounts.size > 1) {
                T("Show on \"Who's watching?\"", 15.sp, LocalLumen.current.textDim, FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp, start = 4.dp))
                accounts.forEach { a ->
                    val key = LumenData.accountKey(a)
                    val off = c.hiddenAccounts.split('\n').filter { it.isNotBlank() }
                    SwitchRow(a.name ?: key, if (a.isSelected) "$key · in use now (always shown)" else key, key !in off) { on ->
                        c.hiddenAccounts = (if (on) off - key else off + key).distinct().joinToString("\n"); c.save()
                    }
                }
            }
        }
    }
}

private fun LazyListScope.smartTubeSection() {
    item {
        val ctx = LocalContext.current
        val items = remember { LumenData.settingItems(ctx) }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.forEach { it2 -> SettingRow(it2.title, null, null, onClick = { it2.onClick?.run() }) }
        }
    }
}

private fun LazyListScope.aboutSection() {
    item {
        val c = LocalConfig.current
        val ctx = LocalContext.current
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            SettingRow(
                "Klio ${KlioUpdater.currentName}",
                KlioUpdater.status ?: if (KlioUpdater.canUpdate) "Updates itself from GitHub — OK checks now" else "Built on a computer without the update key — updates by hand",
                null,
                onClick = { if (KlioUpdater.ready != null) KlioUpdater.prompt = true else scope.launch { KlioUpdater.check(ctx, manual = true) }; Unit },
            )
            SettingRow("Reset Klio's settings", "Back to how Klio came (SmartTube's own settings stay)", null, onClick = {
                c.reset(); (ctx as? LumenActivity)?.recreate()
            })
        }
    }
}

/** The design card to put focus back on after a design change. */
object DesignFocus { var pending: Design? = null }

@Composable
private fun DesignCard(d: Design, selected: Boolean, onClick: () -> Unit) {
    val t = LocalLumen.current
    val th = themeFor(d)
    val me = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (DesignFocus.pending == d) {
            for (i in 0 until 15) { kotlinx.coroutines.delay(80); if (runCatching { me.requestFocus() }.isSuccess) break }
            DesignFocus.pending = null
        }
    }
    Focusable(Modifier.focusRequester(me), onClick = onClick) { f ->
        Column(
            Modifier.width(250.dp).focusLook(f, 20.dp).clip(RoundedCornerShape(20.dp))
                .background(Brush.linearGradient(th.backdrop.take(3)))
                .border(if (selected || f) 3.dp else 1.dp, if (selected || f) th.focusBrush else SolidColor(t.glassBorder), RoundedCornerShape(20.dp))
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(th.accent)); Spacer(Modifier.width(6.dp))
                Box(Modifier.size(12.dp).clip(CircleShape).background(th.accent2)); Spacer(Modifier.width(10.dp))
                T(d.label, 18.sp, Color.White, FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            T(d.detail, 12.sp, Color(0xCCFFFFFF), maxLines = 2)
            if (selected) T("✓ In use", 13.sp, Color.White, FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        }
    }
}
