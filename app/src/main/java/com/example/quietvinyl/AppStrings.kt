package com.example.quietvinyl

import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

data class AppStrings(
    val isEnglish: Boolean,
    val waitingTitle: String,
    val waitingSubtitle: String,
    val nowPlayingFallback: String,
    val permissionMessage: String,
    val permissionButton: String,
    val catDisc: String,
    val catTonearm: String,
    val catTitle: String,
    val catControls: String,
    val catProgress: String,
    val catLyrics: String,
    val catGestures: String,
    val toggleTonearm: String,
    val toggleLyrics: String,
    val toggleDiscScrub: String,
    val toggleTonearmScrub: String,
    val toggleHaptics: String,
    val gestureHint: String,
    val lblSize: String,
    val lblZoom: String,
    val lblHorizontal: String,
    val lblVertical: String,
    val lblAngle: String,
    val lblMargin: String,
    val lblSeekY: String,
    val lblSeekW: String,
    val lblCtrlY: String,
    val lblCtrlScale: String,
    val lblOpacity: String,
    val lblLineGap: String,
    val lblWeight: String,
    val lblScrubSpeed: String,
    val lblHaptics: String,
    val lblBlur: String,
    val lblDimming: String,
    val lblBrightness: String,
    val unitOff: String,
    val unitSec: String,
    val rangePrefix: String,
    val tabBg: String,
    val tabDisc: String,
    val tabTheme: String,
    val tabDisplay: String,
    val tabSettings: String,
    val albumBackdrop: String,
    val bgAtmosphere: String,
    val bgFraming: String,
    val bgOledHint: String,
    val hdAlbumArt: String,
    val hdArtOnHint: String,
    val hdArtOffHint: String,
    val vinylFinish: String,
    val sheenBreath: String,
    val translucentVinyl: String,
    val deadWaxArc: String,
    val deadWaxEtching: String,
    val deadWaxPlaceholder: String,
    val themeHeaderPrefix: String,
    val burnInGuard: String,
    val preview3s: String,
    val restoreBrightness: String,
    val pureBlackIdle: String,
    val pureViewMode: String,
    val copyPresetCode: String,
    val importPresetCode: String,
    val burnInOnHint: String,
    val burnInOffHint: String,
    val importSubtitle: String,
    val importPlaceholder: String,
    val toastPresetCopied: String,
    val toastClipboardEmpty: String,
    val toastImportOk: String,
    val toastImportFail: String,
    val settingsLanguageTitle: String,
    val langSystem: String,
    val langZh: String,
    val langEn: String,
    val settingsLanguageHint: String,
    // Gesture Guide Dialog
    val openGestureGuide: String,
    val guideTitle: String,
    val guideSubtitle: String,
    val guideDiscTitle: String,
    val guideDiscDesc: String,
    val guideArmTitle: String,
    val guideArmDesc: String,
    val guideTitleTitle: String,
    val guideTitleDesc: String,
    val guideScrubTitle: String,
    val guideScrubDesc: String,
    val guideGotIt: String,
    // Widget Config Activity
    val widgetTurntableTitle: String,
    val widgetVinylTitle: String,
    val widgetPlaying: String,
    val widgetPaused: String,
    val widgetChassisAlpha: String,
    val widgetButtonAlpha: String,
    val widgetSheen: String,
    val widgetHideWhenPaused: String,
    val widgetApply: String
) {
    fun profileName(key: LayoutProfileKey): String = if (!isEnglish) {
        key.displayName
    } else {
        when (key) {
            LayoutProfileKey.SQUARE_CLASSIC -> "Cover Classic"
            LayoutProfileKey.SQUARE_ZOOMED -> "Cover Zoom"
            LayoutProfileKey.PORTRAIT_CLASSIC -> "Portrait"
            LayoutProfileKey.PORTRAIT_ZOOMED -> "Portrait Zoom"
            LayoutProfileKey.LANDSCAPE_CLASSIC -> "Landscape"
            LayoutProfileKey.LANDSCAPE_ZOOMED -> "Landscape Zoom"
        }
    }

    fun anchorLabel(anchor: ZoomAnchor): String = if (!isEnglish) {
        anchor.label
    } else {
        when (anchor) {
            ZoomAnchor.AUTO -> "Auto"
            ZoomAnchor.TOP_LEFT -> "Top Left"
            ZoomAnchor.TOP_RIGHT -> "Top Right"
            ZoomAnchor.LEFT -> "Left"
            ZoomAnchor.RIGHT -> "Right"
            ZoomAnchor.BOTTOM -> "Bottom"
        }
    }

    fun themeLabel(preset: VinylThemePreset): String = if (!isEnglish) {
        preset.label
    } else {
        when (preset.id) {
            "ocean" -> "Deep Ocean"
            "mono" -> "Pure Silver"
            "gold" -> "Champagne Gold"
            "mint" -> "Sage Green"
            "lavender" -> "Misty Lavender"
            "rose" -> "Dusty Rose"
            "crimson" -> "Vintage Crimson"
            "dynamic" -> "Album Accent"
            else -> preset.label
        }
    }

    fun formFactorLabel(ff: TurntableFormFactor): String = if (!isEnglish) {
        ff.label
    } else {
        when (ff) {
            TurntableFormFactor.SQUARE -> "1:1"
            TurntableFormFactor.MEDIUM -> "Med"
            TurntableFormFactor.FULL -> "Wide"
            TurntableFormFactor.ULTRA_WIDE -> "Ultra"
            TurntableFormFactor.PORTRAIT_MEDIUM -> "Tall"
            TurntableFormFactor.PORTRAIT_TALL -> "Long"
        }
    }
}

val ZhAppStrings = AppStrings(
    isEnglish = false,
    waitingTitle = "等待播放中",
    waitingSubtitle = "請在背景開啟音樂播放",
    nowPlayingFallback = "音樂播放中",
    permissionMessage = "請開啟「通知讀取權限」\n以同步背景音樂播放（Spotify、YT Music 等）",
    permissionButton = "前往開啟權限",
    catDisc = "唱片",
    catTonearm = "唱臂",
    catTitle = "歌名",
    catControls = "按鍵",
    catProgress = "進度",
    catLyrics = "歌詞",
    catGestures = "互動",
    toggleTonearm = "顯示極簡唱臂",
    toggleLyrics = "顯示同步歌詞",
    toggleDiscScrub = "搓唱片調進度（DJ 轉盤手感）",
    toggleTonearmScrub = "拖曳唱臂調進度（真實黑膠落針）",
    toggleHaptics = "落針與搓碟微觸覺回饋",
    gestureHint = "在唱片畫圓滑動可快轉／倒帶，抓著唱臂內外滑動可直接落針跳轉；皆於放手時送出進度，不影響長按放大與唱臂設定",
    lblSize = "大小",
    lblZoom = "縮放",
    lblHorizontal = "左右",
    lblVertical = "上下",
    lblAngle = "角度",
    lblMargin = "邊距",
    lblSeekY = "進度條上下",
    lblSeekW = "進度條大小",
    lblCtrlY = "按鍵上下",
    lblCtrlScale = "按鍵大小",
    lblOpacity = "透明",
    lblLineGap = "間距",
    lblWeight = "粗細",
    lblScrubSpeed = "圈速",
    lblHaptics = "震度",
    lblBlur = "模糊",
    lblDimming = "暗度",
    lblBrightness = "亮度",
    unitOff = "無",
    unitSec = "秒",
    rangePrefix = "範圍：",
    tabBg = "背景",
    tabDisc = "盤面",
    tabTheme = "配色",
    tabDisplay = "護螢幕",
    tabSettings = "設定",
    albumBackdrop = "專輯背景",
    bgAtmosphere = "質感",
    bgFraming = "取景比例",
    bgOledHint = "目前為純黑 OLED 模式，開啟後可將專輯封面設為毛玻璃背景",
    hdAlbumArt = "清晰專輯封面 (1000×1000)",
    hdArtOnHint = "已開啟外部高畫質封面；若與原版不同，關閉即切回",
    hdArtOffHint = "目前為系統原版封面；開啟可自動補抓高畫質圖",
    vinylFinish = "黑膠盤面質感",
    sheenBreath = "對角光效微幅呼吸",
    translucentVinyl = "半透明彩膠質感",
    deadWaxArc = "空白蠟區收尾弧線",
    deadWaxEtching = "空白蠟區刻字",
    deadWaxPlaceholder = "輸入刻字內容（如 QUIET VINYL）",
    themeHeaderPrefix = "主題與玻璃色 · ",
    burnInGuard = "OLED 防烙印保護",
    preview3s = "預覽 3 秒",
    restoreBrightness = "恢復亮度",
    pureBlackIdle = "待機退回純黑背景",
    pureViewMode = "純觀賞模式（隱藏按鍵／鎖定進度）",
    copyPresetCode = "複製設定碼",
    importPresetCode = "匯入設定碼",
    burnInOnHint = "閒置 12 秒後統一壓低畫面亮度、隱藏控制列並啟用像素微移，防止 OLED 烙印且保留色彩原貌",
    burnInOffHint = "已關閉防烙印：維持完整亮度與常駐顯示，適合當作桌搭擺設",
    importSubtitle = "支援 QV2 壓縮短碼，Android 與網頁互通",
    importPlaceholder = "貼上 QV2:... 或 QV1:... 設定碼",
    toastPresetCopied = "已複製壓縮設定碼（QV2，雙端互通）",
    toastClipboardEmpty = "剪貼簿目前沒有文字",
    toastImportOk = "已成功匯入全部排版與外觀設定",
    toastImportFail = "設定碼格式無效，請確認完整複製",
    settingsLanguageTitle = "介面語言",
    langSystem = "跟隨系統",
    langZh = "繁體中文",
    langEn = "English",
    settingsLanguageHint = "跟隨系統時會依手機預設語言自動切換；手動切換後立即生效，無需重啟",
    openGestureGuide = "查看手勢使用教學",
    guideTitle = "Quiet Vinyl 手勢指南",
    guideSubtitle = "所有設定都藏在極簡手勢裡，隨時可在「唱臂 → 設定」重看",
    guideDiscTitle = "長按／雙擊唱片",
    guideDiscDesc = "切換經典模式與無邊框放大模式",
    guideArmTitle = "長按唱臂",
    guideArmDesc = "開啟背景、盤面質感、配色、防烙印與語言設定",
    guideTitleTitle = "長按歌名",
    guideTitleDesc = "開啟排版工作台，微調元件位置、大小與同步歌詞",
    guideScrubTitle = "拖曳唱臂／搓轉唱片",
    guideScrubDesc = "直接落針跳轉或像 DJ 轉盤般畫圓調整播放進度",
    guideGotIt = "開始使用",
    widgetTurntableTitle = "唱片機外觀",
    widgetVinylTitle = "小工具外觀",
    widgetPlaying = "播放中",
    widgetPaused = "已暫停",
    widgetChassisAlpha = "機身透明度",
    widgetButtonAlpha = "按鈕透明度",
    widgetSheen = "旋轉反光",
    widgetHideWhenPaused = "暫停時隱藏唱片",
    widgetApply = "套用"
)

val EnAppStrings = AppStrings(
    isEnglish = true,
    waitingTitle = "Waiting to Play",
    waitingSubtitle = "Start music in the background",
    nowPlayingFallback = "Now Playing",
    permissionMessage = "Enable Notification Access\nto sync playback from Spotify, YouTube Music, and more",
    permissionButton = "Grant Access",
    catDisc = "Disc",
    catTonearm = "Tonearm",
    catTitle = "Title",
    catControls = "Controls",
    catProgress = "Progress",
    catLyrics = "Lyrics",
    catGestures = "Gestures",
    toggleTonearm = "Show Tonearm",
    toggleLyrics = "Synced Lyrics",
    toggleDiscScrub = "Vinyl Scratch Scrubbing",
    toggleTonearmScrub = "Tonearm Needle Drop",
    toggleHaptics = "Tactile Haptics",
    gestureHint = "Spin the disc to scrub or drag the tonearm to drop the needle. Changes apply on release without affecting long-press gestures.",
    lblSize = "Size",
    lblZoom = "Zoom",
    lblHorizontal = "Horizontal",
    lblVertical = "Vertical",
    lblAngle = "Angle",
    lblMargin = "Margin",
    lblSeekY = "Bar Position",
    lblSeekW = "Bar Width",
    lblCtrlY = "Controls Position",
    lblCtrlScale = "Controls Scale",
    lblOpacity = "Opacity",
    lblLineGap = "Line Gap",
    lblWeight = "Weight",
    lblScrubSpeed = "Scrub Speed",
    lblHaptics = "Haptics",
    lblBlur = "Blur",
    lblDimming = "Dimming",
    lblBrightness = "Idle Brightness",
    unitOff = "Off",
    unitSec = "s",
    rangePrefix = "Range: ",
    tabBg = "Backdrop",
    tabDisc = "Disc",
    tabTheme = "Theme",
    tabDisplay = "Display",
    tabSettings = "Settings",
    albumBackdrop = "Album Backdrop",
    bgAtmosphere = "Atmosphere",
    bgFraming = "Framing",
    bgOledHint = "Pure OLED black is active. Enable to use album art as a frosted backdrop.",
    hdAlbumArt = "HD Album Art (1000×1000)",
    hdArtOnHint = "External HD artwork enabled. Turn off to revert if cover differs.",
    hdArtOffHint = "Using system artwork. Enable to fetch 1000×1000 HD covers.",
    vinylFinish = "Vinyl Finish",
    sheenBreath = "Subtle Sheen Breathing",
    translucentVinyl = "Translucent Colored Vinyl",
    deadWaxArc = "Run-out Groove Arc",
    deadWaxEtching = "Dead-Wax Etching",
    deadWaxPlaceholder = "Custom etching (e.g. QUIET VINYL)",
    themeHeaderPrefix = "Theme & Glass · ",
    burnInGuard = "OLED Burn-in Guard",
    preview3s = "Preview 3s",
    restoreBrightness = "Restore",
    pureBlackIdle = "Pure Black When Idle",
    pureViewMode = "Display Mode (Hide Controls)",
    copyPresetCode = "Copy Code",
    importPresetCode = "Import Code",
    burnInOnHint = "Dims display, hides controls, and shifts pixels after 12s idle to protect OLED panels.",
    burnInOffHint = "Burn-in guard is off. Maintains full brightness for desk setup display.",
    importSubtitle = "Supports QV2 compact codes (Android & Web)",
    importPlaceholder = "Paste QV2:... or QV1:... preset code",
    toastPresetCopied = "Compact preset code copied (QV2)",
    toastClipboardEmpty = "Clipboard is empty",
    toastImportOk = "Layout & appearance presets imported",
    toastImportFail = "Invalid preset code. Please copy the full code.",
    settingsLanguageTitle = "Language",
    langSystem = "System",
    langZh = "繁體中文",
    langEn = "English",
    settingsLanguageHint = "System mode follows your device locale automatically. Changes apply instantly.",
    openGestureGuide = "Gesture Guide",
    guideTitle = "Quiet Vinyl Gestures",
    guideSubtitle = "Everything is hidden behind minimalist gestures. Reopen anytime in Tonearm → Settings.",
    guideDiscTitle = "Hold or Double-tap Disc",
    guideDiscDesc = "Toggle between Classic and borderless Zoom mode",
    guideArmTitle = "Hold Tonearm",
    guideArmDesc = "Open backdrop, vinyl finish, themes, OLED guard & language",
    guideTitleTitle = "Hold Track Title",
    guideTitleDesc = "Open layout studio to fine-tune positions, sizes & synced lyrics",
    guideScrubTitle = "Drag Tonearm / Spin Disc",
    guideScrubDesc = "Drop the needle or scratch the disc to seek smoothly",
    guideGotIt = "Get Started",
    widgetTurntableTitle = "Turntable Style",
    widgetVinylTitle = "Widget Style",
    widgetPlaying = "Playing",
    widgetPaused = "Paused",
    widgetChassisAlpha = "Chassis Opacity",
    widgetButtonAlpha = "Button Opacity",
    widgetSheen = "Rotating Sheen",
    widgetHideWhenPaused = "Hide Disc When Paused",
    widgetApply = "Apply"
)

fun resolveAppStrings(langMode: String): AppStrings = when (langMode) {
    "en" -> EnAppStrings
    "zh" -> ZhAppStrings
    else -> if (Locale.getDefault().language.startsWith("zh", ignoreCase = true)) {
        ZhAppStrings
    } else {
        EnAppStrings
    }
}

val LocalAppStrings = staticCompositionLocalOf { ZhAppStrings }
