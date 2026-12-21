# 依赖与分发记录

本文件记录直接依赖和本次可选构建的主要差异。完整版本可用 Gradle 的 :app:dependencies --configuration debugRuntimeClasspath -PwithFfmpeg=true 核对。正式发行需审核所选构建的传递依赖、NOTICE、解码器来源和分发材料。

| 组件 | 版本 / 标识 | 来源和许可 |
| --- | --- | --- |
| Kotlin、Compose 编译器、KSP | 2.1.20、2.1.20-1.0.32 | [Kotlin](https://github.com/JetBrains/kotlin)、[KSP](https://github.com/google/ksp)，Apache-2.0 |
| AndroidX Compose、Material3、Material Icons、Activity、Lifecycle、Room、WorkManager、DocumentFile、DataStore | BOM 2025.04.01，其他版本见 app/build.gradle.kts | [AndroidX](https://github.com/androidx/androidx)，Apache-2.0 |
| Media3 | 1.7.1 | [AndroidX Media](https://github.com/androidx/media)，Apache-2.0。后台播放采用 [MediaSessionService](https://developer.android.com/media/media3/session/background-playback) |
| Google ML Kit 设备端翻译、语言识别 | 17.0.3、17.0.6 | [Android 端侧翻译](https://developers.google.com/ml-kit/language/translation/android)、[使用指引](https://developers.google.com/ml-kit/language/translation/translation-terms)、[ML Kit 条款](https://developers.google.com/ml-kit/terms) |
| Coil、OkHttp | 2.7.0、4.12.0 | [Coil](https://github.com/coil-kt/coil)、[OkHttp](https://github.com/square/okhttp)，Apache-2.0 |
| 可选 FFmpeg 扩展 | org.jellyfin.media3:media3-ffmpeg-decoder:1.6.1+2 | [Maven POM](https://repo.maven.apache.org/maven2/org/jellyfin/media3/media3-ffmpeg-decoder/1.6.1+2/media3-ffmpeg-decoder-1.6.1+2.pom) 标注 GPLv3，依赖 Media3 1.7.1。[上游源码](https://github.com/jellyfin/jellyfin-androidx-media) |
| Flask、Gunicorn、cryptography、requests | 见 server/update-service/requirements.txt | BSD-3-Clause、MIT、Apache-2.0/BSD、Apache-2.0 |
| Gradle Wrapper、NDK、CMake、JUnit | 仅构建或测试 | 参考各工具发行包附带的许可。原生模块使用 NDK libc++ 静态运行库 |

本地附 [Apache 2.0 文本](licenses/Apache-2.0.txt) 和 [Jellyfin 上游 GPLv3 文本](licenses/GPL-3.0.txt)。未替项目所有者选择应用的商业分发许可证。含 GPL 扩展的 Debug APK 仅作为本地开发验证产物，默认 Release、QA 和发布脚本均不引入该扩展。对外发布任何含该扩展的版本前，请先确定许可证兼容性、对应源码和构建材料、专利及通知义务，参看 [FFmpeg 上游许可说明](https://ffmpeg.org/legal.html)。

联网功能调用 [MusicBrainz](https://musicbrainz.org/doc/MusicBrainz_API) 和 [Cover Art Archive](https://musicbrainz.org/doc/Cover_Art_Archive/API)。未打包这些服务的曲库、歌词库、耳机测量数据或 Google Sans。使用系统字体。测试封面取自用户提供的参考图，仅用于本地验收截图。
