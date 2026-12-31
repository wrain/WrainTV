<p align="center">  
  <img src="app/src/stremio/res/drawable-nodpi/app_logo_wordmark_wrain.png" alt="WrainTV" width="340" />  
</p>

<p align="center">  
  <img src="https://img.shields.io/badge/Platform-Android%20TV-3DDC84?logo=android\&logoColor=white" alt="Android TV" />  
  <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android\&logoColor=white" alt="Android 7.0+" />  
  <img src="https://img.shields.io/badge/Stack-Kotlin%20%C2%B7%20Compose-7F52FF?logo=kotlin\&logoColor=white" alt="Stack" />  
  <img src="https://img.shields.io/badge/License-GPL--3.0-green" alt="License" />  
  [\<img src="https://img.shields.io/github/v/release/wrain/WrainTV?label=Release\&logo=github\&color=7F52FF" alt="Latest Release" />](https://github.com/wrain/WrainTV/releases)  
</p>

---

<p align="center">  
  [界面预览](#界面预览) · [音乐播放体验](#音乐播放体验) · [核心特性](#核心特性) · [下载安装](#下载安装) · [致谢](#致谢)  
</p>

**WrainTV** 是一款面向 Android TV 的影视与音乐播放应用。以 Nuvio 风格重塑大屏视觉与遥控器交互，依托成熟的播放内核与爬虫运行时，在流畅点播与直播之外，为音乐聆听打造了独立的沉浸播放页、在线滚动歌词与纯净无爆音的音频体验。

## 界面预览

### 音乐播放体验

|                                                               |                                                                   |
| :-----------------------------------------------------------: | :---------------------------------------------------------------: |
|                       **音乐播放 · 在线滚动歌词**                       |                              **播放列表**                             |
| <img src="docs/screenshots/music_player.png" alt="音乐播放与滚动歌词"> |    <img src="docs/screenshots/music_playlist.png" alt="音乐播放列表">   |
|                             直播界面优化                            |                            **音乐站点适配优化**                           |
|     <img src="docs/screenshots/music_mv.png" alt="MV 播放态">    |       <img src="docs/screenshots/music_home.png" alt="音乐频道">      |
|                          **音乐站点适配优化**                         |                          **音乐卡片 · 继续观看**                          |
|    <img src="docs/screenshots/music_charts.png" alt="音乐榜单">   | <img src="docs/screenshots/continue_watching.png" alt="继续观看音乐卡片"> |

### 首页与外观

|                                                |                                                       |                                                        |
| :--------------------------------------------: | :---------------------------------------------------: | :----------------------------------------------------: |
|                     **首页**                     |                   **画报模式 · 闲置自动进入**                   |                    **外观设置 · 壁纸与主题**                    |
| <img src="docs/screenshots/home.png" alt="首页"> | <img src="docs/screenshots/cinematic.png" alt="画报模式"> | <img src="docs/screenshots/appearance.png" alt="外观设置"> |

## 音乐播放体验

为遥控器大屏从零打磨的音乐聆听链路，从识别、匹配到播放控制全程独立设计：

- **自动进入音乐模式**：识别音频直链与音乐条目后自动切换音乐播放页，圆形专辑封面搭配实时律动频谱环，播放键带呼吸光晕反馈
- **在线歌词自动匹配**：优先读取音频文件内嵌元信息（歌名、歌手、专辑、封面）发起查询，按「网易云音乐 → LRCLIB → lyrics.ovh」多平台兜底，仅匹配 5 分钟以内音频，标注实际歌词来源
- **大屏滚动歌词**：当前行主题色高亮居中，整行裁切、多行自适应、无底色不遮画面；繁体歌词自动转简，前奏即高亮首行，支持左右键手动浏览、OK 键恢复跟随

## 核心特性

### 界面与交互

- **自定义背景壁纸**：支持设置界面背景壁纸，搭配 9 种主题色、字体大小与字体选择，即时生效
- **画报式首页**：全屏海报轮播与闲置自动进入的画报模式，休眠时长可配置
- **遥控器优先**：方向键导航、焦点记忆、边界循环与返回层级统一处理
- **侧栏导航**：首页、点播、直播、搜索、收藏、连接、设置可排序与显隐
- **统一卡片信息**：继续观看、收藏与历史卡片统一显示音乐图标、站源角标、备注与播放进度

### 直播与扩展

- **直播**：分组选台、节目单、频道收藏与线路切换
- **运行时模块**：按需安装 Python、QuickJS、Node.js、mpv 等模块，爬虫生态可扩展
- **跨屏互动**：网页端远程搜索与推送、独立遥控器、DLNA 投放与接收
- **文件管理**：网页端上传续传、重命名与搬移

### 隐私与更新

- 默认不预置任何数据源，配置完全由用户自行添加
- 开机自启可关闭，避免后台常驻
- 应用更新自动检查，发现新版本提示并支持一键安装

## 下载安装

前往 [Releases](https://github.com/wrain/WrainTV/releases) 下载最新版本，按设备架构选择对应安装包：

| 安装包                       | 适用架构              |
| :------------------------ | :---------------- |
| `WrainTV-armeabi_v7a.apk` | 32 位（armeabi-v7a） |
| `WrainTV-arm64_v8a.apk`   | 64 位（arm64-v8a）   |

支持 Android 7.0（API 24）及以上版本的 Android TV 设备。

## 技术栈

- **界面**：Kotlin、Jetpack Compose、TV Material 3
- **播放**：Media3、mpv、ExoPlayer、自定义 PCM 音频处理链
- **图片与数据**：Coil、TMDB、Gson
- **构建**：Gradle、Android SDK

## 致谢

本项目受益于以下开源项目：

- [FongMi/TV](https://github.com/FongMi/TV) — 播放内核与爬虫生态
- [NuvioTV](https://github.com/NuvioMedia/NuvioTV) — 界面设计与交互范式
- [CatVodSpider](https://github.com/FongMi/CatVodSpider) — 爬虫开发示例
- [Media3](https://developer.android.com/media/media3) 与 [mpv](https://mpv.io/) — 播放引擎
- [LRCLIB](https://lrclib.net/) — 开放歌词库
- [TMDB](https://www.themoviedb.org/) — 影片元数据与海报图片（This product uses the TMDB API but is not endorsed or certified by TMDB.）

## 许可证

本项目遵循 [GPL-3.0](LICENSE.md) 开源协议。你可以自由使用、修改与分发，但须保留相同协议并附带源码。

## 免责声明

本项目仅供个人学习与技术研究使用，请遵守所在地区的法律法规，支持正版内容。项目本身不提供任何片源，内容由用户自行配置的数据源提供，作者不对用户的使用行为承担责任。
