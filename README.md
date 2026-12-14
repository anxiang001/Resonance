# RESONANCE 共鸣 · 0.0.1

**[下载共鸣 0.0.1 测试版 APK](https://github.com/anxiang001/Resonance/releases/download/v0.0.1-qa/Resonance-0.0.1-qa.apk)** · Android 10 及以上 · [版本说明与 SHA-256](https://github.com/anxiang001/Resonance/releases/tag/v0.0.1-qa)

Android 本地音乐播放器，包名 `app.resonance`，versionCode 1。编译和目标 SDK 均为 36。此测试版使用系统解码器和调试签名。将来更换为正式签名版本前，请先在设置中导出加密备份并保存口令。

| 音乐库 | 歌词 | 正在播放 |
| --- | --- | --- |
| ![Library](docs/screens/Library.png) | ![Lyrics](docs/screens/Lyrics.png) | ![Now Playing](docs/screens/NowPlaying.png) |

三张均来自 Android 16 模拟器。测试机导入了合成的音频、参考图中专辑画面的副本与独立 LRC。应用中没有内置这些歌曲、封面或静态页面。

## 使用

1. 下载并安装上方的测试版 APK。自行构建时可按下方说明启用可选的 FFmpeg 扩展。
2. 打开音乐库并扫描设备音乐，或单独授权音乐文件夹。选择文件夹可同时查找同名歌词。Android 系统媒体库扫描仅检索标记为音乐的条目。
3. 点歌曲播放，点封面查看大图，点音质标签查看源音轨和 AudioTrack 配置。点歌词，在左下角导入或修改本地歌词。歌曲菜单可加入歌单、编辑信息、手动查询元数据。
4. 打开设置中的均衡器，可调 GEQ、PEQ、前级、平衡、声场宽度和软限幅。导入配置时建议暂停播放并先降低系统音量。
5. 设置提供手动加密备份和私有服务器合并。正式签名与调试签名不同。更换签名前请导出加密备份并妥善保存口令。更换安装后先重新扫描，再导入备份。

## 构建

使用 JDK 17、Gradle 8.13、AGP 8.13.2、Kotlin 2.1.20、KSP 2.1.20-1.0.32、Build Tools 35.0.0、SDK 36、NDK 27.3.13750724、CMake 3.22.1。设置 JAVA_HOME 和 ANDROID_HOME，或从 Android Studio 打开此目录。Windows 原生编译推荐纯 ASCII 短路径。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest -PwithFfmpeg=true
.\gradlew.bat :app:assembleRelease
```

不传 FFmpeg 开关时使用平台解码路径。未设置外部签名参数时，最后一条命令生成 R8 压缩后的 unsigned APK。正式构建和自建服务部署见 [发布指南](server/update-service/README.md)。没有绑定公网服务器、用户账号或生产密钥。

## 代码导航

工程以单个 app Gradle 模块构建。下列 Kotlin 子目录位于 `app/src/main/java/app/resonance`，当前共用同一包名。

| 位置 | 职责 |
| --- | --- |
| MainActivity、Studio | 生命周期、MediaController、系统权限、状态与页面入口 |
| design、ui | 颜色、形状、封面、背景、三大页面、搜索、设置与弹层 |
| db、model | Room、增量扫描、按页查询与队列恢复 |
| audio、app/src/main/cpp | Media3 服务、AudioProcessor、JNI 和可移植 C++ 双二阶滤波器组 |
| lyrics | 真实时间戳解析、词级偏移、二分定位 |
| network | 主动查询、加密归档、私服合并、更新核验与 WorkManager |
| widget | 可横向调整的桌面控制组件 |
| server/update-service | 独立 Flask + SQLite 后端和发布工具 |

- [设计、已实现能力与限制](docs/STATUS.md)
- [数据库、扫描和迁移](docs/DATABASE.md)
- [测试、性能数据和复现步骤](docs/TESTS.md)
- [音频路径与兼容性](docs/AUDIO.md)
- [第三方依赖与许可证](docs/NOTICES.md)
