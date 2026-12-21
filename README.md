# RESONANCE 共鸣 · 0.0.7

**[下载 0.0.7 通用版 APK](https://github.com/anxiang001/Resonance/releases/download/v0.0.7-qa/Resonance-0.0.7-universal-qa.apk)** · [ARM64 精简版](https://github.com/anxiang001/Resonance/releases/download/v0.0.7-qa/Resonance-0.0.7-arm64-qa.apk) · [版本说明与 SHA-256](https://github.com/anxiang001/Resonance/releases/tag/v0.0.7-qa)

Android 本地音乐播放器，包名 `app.resonance`，versionCode 7。编译和目标 SDK 均为 36。此测试版使用系统解码器和调试签名。将来更换为正式签名版本前，请先在设置中导出加密备份并保存口令。

| 音乐库 | 歌词 | 正在播放 |
| --- | --- | --- |
| ![Library](docs/screens/Library.png) | ![Lyrics](docs/screens/Lyrics.png) | ![Now Playing](docs/screens/NowPlaying.png) |

三张均为 0.0.1 版的 Android 16 模拟器存档。测试机导入了合成的音频、参考图中专辑画面的副本与独立 LRC。应用中没有内置这些歌曲、封面或静态页面。

## 0.0.7 变更

- 在歌词页点右下角 AA，选择靠左、居中或靠右。歌词设置也能调整，原文和译文共用对齐方式。
- 切歌时保留播放页，长歌名在一行内滚动。进入歌词页先定位到当前句，播放时再逐句滚动。
- 延续 0.0.6 同版本补丁。自带译文默认显示，字号范围为 10–60，无歌词时显示「纯音乐，请欣赏」。

通用版适用于 Android 10 及以上的 arm64-v8a、armeabi-v7a 和 x86_64 设备。确定是 64 位 ARM 设备的用户也可以下载精简版。系统限制读取同目录 LRC 时，可在音乐库的「文件夹」页授权音乐目录。

## 0.0.6 变更

同版本补丁默认显示歌词文件自带的译文，点翻译键可隐藏。机翻仍需手动确认。读取完成后若未找到可显示的歌词，歌词页显示「纯音乐，请欣赏」。

启动后自动检查旧曲库和新增音频中的内嵌歌词，已授权目录和系统允许读取的同名 LRC 也会自动关联。打开歌词页时优先检查当前歌曲。歌词页保留字号（10–60）与翻译控件，移除手动导入和编辑入口。同步需要有效时间戳，没有时间轴的文本可手动浏览。

音乐库「全部」页保持标题高度稳定，滚动到底时「新建歌单」和底部播放条之间保留间距。

## 0.0.5 变更

歌词右下角的翻译键位于字号键上方。译文默认隐藏，优先使用本地双语歌词，原文与译文共用原有时间轴。没有本地译文时可选择 Google ML Kit 端侧翻译，首次使用需要联网下载语言包。没有重新引入在线歌词匹配。

Android 的媒体库可以提供歌曲，但同目录的独立歌词文件还需要读取授权。通过音乐库「文件夹」添加歌曲目录后会读取同名 LRC。

## 0.0.4 变更

只显示本地原词，移除在线歌词匹配、机翻及译文显示。右下角的 AA 按钮展开字号滑块。

修复内嵌纯文本会覆盖同步歌词的问题。播放时重新检查音频里的歌词标签，优先使用带有多个时间点的歌词，保留原有手动编辑内容。歌词来源页显示读到的时间点数量。

## 0.0.3 变更

音乐库作为启动页，列表会跟随当前曲目。文件夹分类集中提供添加和重新扫描。支持自定义歌单和调色盘。仅移除文件夹会保留源文件，后台扫描会跳过该目录，主动重新扫描会恢复。永久删除需授权并确认整个目录。

带时间轴的歌词按播放器进度居中。无时间轴的纯文本保留手动浏览。

## 使用

1. 安装与目标版本对应的 APK。自行构建时可按下方说明启用可选的 FFmpeg 扩展。
2. 打开音乐库并扫描设备音乐，或单独授权音乐文件夹。选择文件夹可同时查找同名歌词。Android 系统媒体库扫描仅检索标记为音乐的条目。
3. 点歌曲播放，点封面查看大图，点音质标签查看源音轨和 AudioTrack 配置。歌词页会自动显示读到的歌词。歌曲菜单可加入歌单、编辑信息、手动查询元数据。
4. 打开设置中的均衡器，可调 GEQ、PEQ、前级、平衡、声场宽度和软限幅。导入配置时建议暂停播放并先降低系统音量。
5. 设置提供手动加密备份和私有服务器合并。正式签名与调试签名不同。更换签名前请导出加密备份并妥善保存口令。更换安装后先重新扫描，再导入备份。

## 构建

使用 JDK 17、Gradle 8.13、AGP 8.13.2、Kotlin 2.1.20、KSP 2.1.20-1.0.32、Build Tools 35.0.0、SDK 36、NDK 27.3.13750724、CMake 3.22.1。设置 JAVA_HOME 和 ANDROID_HOME，或从 Android Studio 打开此目录。Windows 原生编译推荐纯 ASCII 短路径。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest -PwithFfmpeg=true
.\gradlew.bat :app:assembleRelease
.\gradlew.bat :app:assembleRelease -Parm64Only=true
```

不传 FFmpeg 开关时使用平台解码路径。未设置外部签名参数时，后两条命令分别生成通用版和 ARM64 版 R8 压缩后的 unsigned APK。正式构建和自建服务部署见 [发布指南](server/update-service/README.md)。没有绑定公网服务器、用户账号或生产密钥。

## 代码导航

工程以单个 app Gradle 模块构建。下列 Kotlin 子目录位于 `app/src/main/java/app/resonance`，当前共用同一包名。

| 位置 | 职责 |
| --- | --- |
| MainActivity、Studio | 生命周期、MediaController、系统权限、状态与页面入口 |
| design、ui | 颜色、形状、封面、背景、三大页面、搜索、设置与弹层 |
| db、model | Room、增量扫描、按页查询与队列恢复 |
| audio、app/src/main/cpp | Media3 服务、AudioProcessor、JNI 和可移植 C++ 双二阶滤波器组 |
| lyrics | 本地时间戳解析、原文识别与二分定位 |
| network | 主动查询、加密归档、私服合并、更新核验与 WorkManager |
| widget | 可横向调整的桌面控制组件 |
| server/update-service | 独立 Flask + SQLite 后端和发布工具 |

- [设计、已实现能力与限制](docs/STATUS.md)
- [数据库、扫描和迁移](docs/DATABASE.md)
- [测试、性能数据和复现步骤](docs/TESTS.md)
- [音频路径与兼容性](docs/AUDIO.md)
- [第三方依赖与许可证](docs/NOTICES.md)
