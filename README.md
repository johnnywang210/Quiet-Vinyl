# Quiet Vinyl

https://github.com/user-attachments/assets/6d58208c-28a0-4528-ba72-9245fd3b30e9


> **A minimalist OLED vinyl turntable player for Android.**  
> **專為 OLED 螢幕與桌搭打造的極簡黑膠唱機播放器（Android 原生版）**

🌐 Looking for the browser version? Visit **[Quiet Vinyl Web](https://github.com/johnnywang210/quiet-vinyl-web)** · **[Live Demo](https://johnnywang210.github.io/quiet-vinyl-web/)**  
🌐 瀏覽器 **[Quiet Vinyl Web](https://github.com/johnnywang210/quiet-vinyl-web)** · **[線上預覽](https://johnnywang210.github.io/quiet-vinyl-web/)**

---

## ✨ Features / 核心特色

- **Material 3 Expressive UI** — Borderless tonal surfaces, morphing icon tabs, and spring-driven animations.  
  無描邊 Material 3 Expressive 介面、純圖示形變分頁與阻尼彈簧動畫。
- **Realistic Vinyl & Tonearm Physics** — Spin-up/down inertia, translucent colored vinyl finish, subtle breathing sheen, run-out groove arc, and custom dead-wax etching.  
  真實黑膠啟動／停止慣性、半透明彩膠質感、對角光效微幅呼吸、空白蠟區收尾弧線與自訂刻字。
- **Tactile Gestures** — Spin the disc like a DJ turntable or drag the tonearm to drop the needle with adjustable haptic feedback.  
  搓轉唱片調整進度、拖曳唱臂真實落針跳轉，並提供可調強度的微觸覺回饋。
- **Synced Lyrics & HD Artwork** — 4-line asymmetric scrolling lyrics via LRCLIB and optional 1000×1000 HD album art upgrade.  
  串接 LRCLIB 四層非對稱同步歌詞，並支援選用 1000×1000 高畫質專輯封面補抓。
- **OLED Burn-in Guard** — Unified idle dimming, auto-hiding controls, and subtle pixel shifting for desk setup displays.  
  閒置後統一壓暗畫面、隱藏控制列並啟用像素微移防烙印，適合長時間作為桌搭擺設。
- **Home Screen Widgets** — Two minimalist widgets (*Minimal Vinyl* & *Minimal Turntable*) with live theme syncing, rotating sheen, and configurable opacity.  
  內建「純黑膠」與「極簡唱片機」兩款桌面小工具，支援主題色連動、旋轉反光、透明度調整與雙語設定頁。
- **Adaptive Layout & `QV2:` Preset Sync** — Scales across phones, foldable cover screens, and tablets (portrait & landscape). Share full layouts between Android & Web via compact `QV2:` codes.  
  跨手機、摺疊外螢幕與平板（直向／橫向）等比例縮放，並支援透過 `QV2:` 壓縮短碼與網頁版互通設定（內建 64 KB 解壓上限防護）。
- **Bilingual Support** — Instant switching between Traditional Chinese (TW), English, and System locale, including a built-in first-launch gesture guide.  
  內建繁體中文、English 與跟隨系統即時切換，首次開啟附極簡手勢指南（可隨時於設定頁重開）。

---

## 🎛️ Gesture Guide / 手勢操作指南

| Gesture / 手勢 | Action / 功能 |
| :--- | :--- |
| **Hold or Double-tap Disc** / 長按或雙擊唱片 | Toggle Classic & borderless Zoom mode / 切換經典模式與無邊框放大模式 |
| **Hold Tonearm** / 長按唱臂 | Open Backdrop, Disc Finish, Theme, OLED Guard & Settings / 開啟背景、盤面質感、配色、防烙印與語言設定 |
| **Hold Track Title** / 長按歌名 | Open Layout Studio & Synced Lyrics settings / 開啟排版工作台與同步歌詞設定 |
| **Spin Disc / Drag Tonearm** / 搓轉唱片或拖曳唱臂 | Seek playback smoothly / 畫圓快轉倒帶或直接落針跳轉 |

---

## 📦 Installation / 下載與安裝

**Requirements / 系統需求：** Android 8.0+ (`minSdk 26`)

1. Download the latest `v1.0.0` APK from **[Releases](https://github.com/johnnywang210/Quiet-Vinyl/releases)**.  
   前往 **[Releases](https://github.com/johnnywang210/Quiet-Vinyl/releases)** 下載最新 `v1.0.0` APK 檔案。
2. Install the APK and enable **Notification Access** so Quiet Vinyl can sync playback from Spotify, YouTube Music, etc.  
   安裝後開啟「通知讀取權限」，即可同步背景音樂播放（Spotify、YouTube Music 等）。
3. > **Note / 提醒：** Because this is a free open-source APK built directly via GitHub Actions (not distributed on Google Play), Android may display a Play Protect warning during installation. Tap **More details → Install anyway** to proceed.  
   > 本專案為免費開源並由 GitHub Actions 直接編譯，安裝時若出現 Google Play 安全防護提示屬正常現象，點選「更多詳細資訊 → 仍要安裝」即可繼續。

---

## 🛠️ Tech Stack / 開發技術

- Kotlin · Jetpack Compose · Material 3 Expressive · Android AppWidget · GitHub Actions CI

---

## 📄 License / 授權條款

Released under the [MIT License](LICENSE).  
本專案採用 [MIT License](LICENSE) 開源授權。
