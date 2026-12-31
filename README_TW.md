<p align="center">
  <a href="README.md">简体中文</a> · 繁體中文 · <a href="README_EN.md">English</a>
</p>

<p align="center">
  <img src="app/src/stremio/res/drawable-nodpi/app_logo_wordmark_wrain.png" alt="WrainTV" width="340" />
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%20TV-3DDC84?logo=android&logoColor=white" alt="Android TV" />
  <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/Stack-Kotlin%20%C2%B7%20Compose-7F52FF?logo=kotlin&logoColor=white" alt="Stack" />
  <img src="https://img.shields.io/badge/License-GPL--3.0-green" alt="License" />
  <a href="https://github.com/wrain/WrainTV/releases"><img src="https://img.shields.io/github/v/release/wrain/WrainTV?label=Release&logo=github&color=7F52FF" alt="Latest Release" /></a>
</p>

---

<p align="center">
  <a href="#介面預覽">介面預覽</a> · <a href="#音樂播放體驗">音樂播放體驗</a> · <a href="#核心特性">核心特性</a> · <a href="#下載安裝">下載安裝</a> · <a href="#致謝">致謝</a>
</p>

**WrainTV** 是一款面向 Android TV 的影視與音樂播放應用。以 Nuvio 風格重塑大螢幕視覺與遙控器互動，依託成熟的播放核心與爬蟲執行環境，在流暢點播與直播之外，為音樂聆聽打造了獨立的沉浸播放頁、線上滾動歌詞與純淨無爆音的音訊體驗。

## 介面預覽

### 首頁與外觀

|                                                |                                                       |                                                        |
| :--------------------------------------------: | :---------------------------------------------------: | :----------------------------------------------------: |
|                     **首頁**                     |                   **畫報模式 · 閒置自動進入**                   |                    **外觀設定 · 桌布與主題**                    |
| <img src="docs/screenshots/home.png" alt="首頁"> | <img src="docs/screenshots/cinematic.png" alt="畫報模式"> | <img src="docs/screenshots/appearance.png" alt="外觀設定"> |

### 音樂播放體驗

|                                                               |                                                                   |
| :-----------------------------------------------------------: | :---------------------------------------------------------------: |
|                       **音樂播放 · 線上滾動歌詞**                       |                              **播放清單**                             |
| <img src="docs/screenshots/music_player.png" alt="音樂播放與滾動歌詞"> |    <img src="docs/screenshots/music_playlist.png" alt="音樂播放清單">   |
|                          **音樂站台適配優化**                         |                          **音樂卡片 · 繼續觀看**                          |
|       <img src="docs/screenshots/music_home.png" alt="音樂頻道">      | <img src="docs/screenshots/continue_watching.png" alt="繼續觀看音樂卡片"> |

## 音樂播放體驗

為遙控器大螢幕打造的獨立音樂聆聽體驗：

- **自動音樂模式**：音訊直鏈與音樂條目自動進入專屬播放頁
- **線上歌詞匹配**：多平台兜底，自動匹配同步歌詞
- **大螢幕滾動歌詞**：當前行高亮居中，跟隨播放平滑滾動

## 核心特性

### 介面與互動

- **自訂背景桌布**：支援設定介面背景桌布，搭配 9 種主題色、字體大小與字體選擇，即時生效
- **畫報式首頁**：全螢幕海報輪播與閒置自動進入的畫報模式，休眠時長可設定
- **遙控器優先**：方向鍵導覽、焦點記憶、邊界循環與返回層級統一處理
- **側欄導覽**：首頁、點播、直播、搜尋、收藏、連線、設定可排序與顯隱
- **統一卡片資訊**：繼續觀看、收藏與歷史卡片統一顯示音樂圖示、站台來源角標、備註與播放進度

### 直播與擴充

- **直播**：分組選台、節目表、頻道收藏與線路切換
- **執行環境模組**：按需安裝 Python、QuickJS、Node.js、mpv 等模組，爬蟲生態可擴充
- **跨螢幕互動**：網頁端遠端搜尋與推送、獨立遙控器、DLNA 投放與接收
- **檔案管理**：網頁端上傳續傳、重新命名與搬移

### 隱私與更新

- 預設不預置任何資料來源，設定完全由使用者自行新增
- 開機自啟可關閉，避免背景常駐
- 應用更新自動檢查，發現新版本提示並支援一鍵安裝

## 下載安裝

前往 [Releases](https://github.com/wrain/WrainTV/releases) 下載最新版本，依裝置架構選擇對應安裝包：

| 安裝包                       | 適用架構              |
| :------------------------ | :---------------- |
| `WrainTV-armeabi_v7a.apk` | 32 位元（armeabi-v7a） |
| `WrainTV-arm64_v8a.apk`   | 64 位元（arm64-v8a）   |

支援 Android 7.0（API 24）及以上版本的 Android TV 裝置。

## 技術棧

- **介面**：Kotlin、Jetpack Compose、TV Material 3
- **播放**：Media3、mpv、ExoPlayer、自訂 PCM 音訊處理鏈
- **圖片與資料**：Coil、TMDB、Gson
- **建置**：Gradle、Android SDK

## 致謝

本專案受益於以下開源專案：

- [FongMi/TV](https://github.com/FongMi/TV) — 播放核心與爬蟲生態
- [NuvioTV](https://github.com/NuvioMedia/NuvioTV) — 介面設計與互動範式
- [CatVodSpider](https://github.com/FongMi/CatVodSpider) — 爬蟲開發範例
- [Media3](https://developer.android.com/media/media3) 與 [mpv](https://mpv.io/) — 播放引擎
- [LRCLIB](https://lrclib.net/) — 開放歌詞庫
- [TMDB](https://www.themoviedb.org/) — 影片中繼資料與海報圖片（This product uses the TMDB API but is not endorsed or certified by TMDB.）

## 授權條款

本專案遵循 [GPL-3.0](LICENSE.md) 開源授權。你可以自由使用、修改與散播，但須保留相同授權並附上原始碼。

## 免責聲明

本專案僅供個人學習與技術研究使用，請遵守所在地區的法律法規，支持正版內容。專案本身不提供任何片源，內容由使用者自行設定的資料來源提供，作者不對使用者的使用行為承擔責任。
