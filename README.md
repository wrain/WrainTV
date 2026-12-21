<p align="center">
  <img src="app/src/stremio/res/drawable-nodpi/app_logo_wordmark_wrain.png" alt="WrainTV" width="340" />
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%20TV-3DDC84?logo=android&logoColor=white" alt="Android TV" />
  <img src="https://img.shields.io/badge/Stack-Kotlin%20%C2%B7%20Compose-7F52FF?logo=kotlin&logoColor=white" alt="Stack" />
  <img src="https://img.shields.io/badge/License-GPL--3.0-green" alt="License" />
</p>

---

**WrainTV** 是基于 [FongMi/TV](https://github.com/FongMi/TV) 二开的 Android TV 播放器，使用 Jetpack Compose 重制界面，采用 Nuvio 风格设计。它保留上游成熟的播放内核与爬虫运行时，将重心放在遥控器交互与大屏观影体验上。

- 上游项目：[FongMi/TV](https://github.com/FongMi/TV)
- 界面设计参考：[NuvioTV](https://github.com/NuvioMedia/NuvioTV)
- 应用包名：`com.wrain.tv` · 当前版本：1.0.0

## 界面预览

| | |
| :---: | :---: |
| <img src="docs/screenshots/home.png" alt="画报模式" width="100%" /> | <img src="docs/screenshots/home_hero.png" alt="首页全屏海报" width="100%" /> |
| <img src="docs/screenshots/cinematic.png" alt="首页" width="100%" /> | <img src="docs/screenshots/detail.png" alt="详情与选集" width="100%" /> |

## 核心特性

### 界面与交互

- **画报式首页**：全屏海报轮播与闲置自动进入的画报模式，休眠时长可配置
- **遥控器优先**：方向键导航、焦点记忆、边界循环与返回层级统一处理
- **侧栏导航**：首页、点播、直播、搜索、收藏、连接、设置可排序与显隐，历史默认隐藏
- **外观设置**：首页全屏海报、紧凑海报、焦点缩放等选项即时生效

### 点播与播放

- **跨站并行搜索**：多站点同时检索，结果增量加载，按站点切换线路
- **元数据补齐**：自动从 TMDB 获取海报、评分、演职员与简介
- **播放控制**：倍速、选集、换源、字幕、弹幕、画中画、后台音频、片头片尾与下一集预载
- **线路择优**：无历史记录时，依据最近观看记录筛选可搜索、可换源的站点

### 直播与扩展

- **直播**：分组选台、节目单、频道收藏与线路切换
- **运行时模块**：按需安装 Python、QuickJS、Node.js、mpv 等模块，爬虫生态可扩展
- **跨屏互动**：网页端远程搜索与推送、独立遥控器、DLNA 投放与接收
- **文件管理**：网页端上传续传、重命名与搬移

### 隐私与更新

- 默认不预置任何数据源，配置完全由用户自行添加
- 开机自启可关闭，避免后台常驻
- 应用更新自动检查，发现新版本提示并支持一键安装

## 技术栈

- **界面**：Kotlin、Jetpack Compose、TV Material 3
- **播放**：Media3、mpv、ExoPlayer
- **图片与数据**：Coil、TMDB、Gson
- **构建**：Gradle、Android SDK

底层沿用 FongMi/TV 的播放内核与爬虫运行时，stremio flavor 的界面代码独立放在 `app/src/stremio/`，上游同步时互不干扰。

## 致谢

本项目受益于以下开源项目：

- [FongMi/TV](https://github.com/FongMi/TV) — 播放内核与爬虫生态
- [NuvioTV](https://github.com/NuvioMedia/NuvioTV) — 界面设计与交互范式
- [CatVodSpider](https://github.com/FongMi/CatVodSpider) — 爬虫开发示例
- [Media3](https://developer.android.com/media/media3) 与 [mpv](https://mpv.io/) — 播放引擎

## 许可证

本项目遵循 [GPL-3.0](LICENSE.md) 开源协议。你可以自由使用、修改与分发，但须保留相同协议并附带源码。

## 免责声明

本项目仅供个人学习与技术研究使用，请遵守所在地区的法律法规，支持正版内容。项目本身不提供任何片源，内容由用户自行配置的数据源提供，作者不对用户的使用行为承担责任。
