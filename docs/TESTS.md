# 测试与性能记录 · 2026-12-14

## 结果

在 Windows 本机的独立 Android 16 API 36 x86_64 模拟器上验证。默认显示为 1080×2360、440 dpi、手势导航。4 核、2304 MB 内存、WHPX、SwiftShader，使用 -no-audio，因此验证到播放器状态、解码 PCM 和 AudioTrack，不包括物理扬声器听感。

| 验收项 | 本次结果 | 证据 |
| --- | --- | --- |
| JVM 单测 | 5 通过，覆盖时间戳、词级时间、双语、字幕、格式显示、参数和图形预设 | [歌词](evidence/TEST-app.resonance.LyricsTest.xml) · [EQ](evidence/TEST-app.resonance.EqTest.xml) |
| Android 仪器测试 | 6 通过，含扫描解码、DSP、万首数据、Room 迁移、加密和更新证书 | [运行结果](evidence/device.txt) · [PCM 数据](evidence/audio.txt) |
| Python 后端 | 2 通过，真实 APK 经 aapt 与 apksigner 读取，临时 P-256 密钥签署清单，检查未授权、篡改、错误摘要、频道、历史、续传、撤回、同步版本冲突 | [服务输出](evidence/server.txt) |
| 实际交互 | 拖动至 132337 ms，后退至 123111 ms，前进至 133863 ms，点歌词回到 60000 ms，暂停成功。后台恢复后用媒体键切到索引 4 再返回 3 | [自动化操作](evidence/smoke.txt) · [会话快照](evidence/interactions.txt) |
| 页面 | 无内容时申请权限，扫描 8 首，实际播放并导入同名测试 LRC。检查普通竖屏、横屏、深色、320dp 窄屏、1.5 倍字体和关闭动画 | [页面目录](screens/) |
| 构建 | Debug 带可选 FFmpeg 扩展，签名验证通过。Release 运行 R8 和资源压缩，不含 FFmpeg。另用调试签名制作同一 Release 的 QA 副本，覆盖安装、启动和播放成功 | [Debug](evidence/finalDebug.log) · [Release](evidence/finalRelease.log) · [签名](evidence/signature.txt) · [QA](evidence/r8-smoke.txt) |

### 可复核的单次测量

| 指标 | 测量值 | 范围 |
| --- | ---: | --- |
| EQ 1 kHz，设定 +6 dB | +5.99993 dB | 48 kHz，幅度 4000，后 24000 个样本能量比 |
| 大增益软限幅输出峰值 | 32700 | 16 位样本，额外 +18 dB 前级，另检查旁路能量一致 |
| Room 写入 10000 行 | 930 ms | 20 批，内存数据库，含构造对象 |
| 首批 100 首、单曲检索、80 个歌手分组 | 合计 42 ms | 同一内存库，不代表手机存储扫描 |
| 冷启动 TotalTime | Debug 3240 ms，压缩 QA 1203 ms | am start -W，各一次，模拟器负载变化，不作性能保证 |
| 音乐库播放期间进程内存 | PSS 155025 KB，RSS 301028 KB | [dumpsys meminfo](evidence/meminfo.txt) 单点采样，迁移改动前的同版调试构建 |

## 复现

在专用的空白测试模拟器执行。AudioTest 会扫描该设备的音乐库并校验固定的 8 个测试文件，避免在用户日常手机上跑。需将 platform-tools 与 build-tools/35.0.0 加入 PATH。脚本使用 PowerShell 7。传入本次用户提供的 1536×1024 参考图原件，测试夹具只在本机生成。未把私有原图打包进仓库。

```powershell
$env:ANDROID_SERIAL="emulator-5584"
$env:BUILD_TOOLS=Join-Path $env:ANDROID_HOME 'build-tools/35.0.0'
python -m pip install imageio-ffmpeg
.\scripts\fixtures.ps1 -Reference $ReferenceImage -Out "$env:TEMP\resonance-fixtures"
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest -PwithFfmpeg=true
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
$files=@('Signal.wav','Signal.aac','Signal.opus','Signal.ogg','Beyond the Silence.flac','Still Waters.mp3','Daybreak.m4a','Petal.flac')
foreach($item in $files){ adb push "$env:TEMP\resonance-fixtures\$item" "/sdcard/Music/$item" }
adb push scripts/test.lrc /sdcard/Download/
adb shell content call --uri content://media --method scan_volume --arg external_primary
adb shell am start -W -n app.resonance/.MainActivity
```

在系统对话框允许音乐权限，打开 Beyond the Silence，在歌词设置导入 Download 下的 test.lrc 并保存，回到音乐库。测试脚本预期该歌为最近加入列表第 4 行。仪器测试亦可先独立运行。坐标回归脚本针对上述尺寸、英文系统界面、1.0 字体和手势导航。

```powershell
adb shell am instrument -w app.resonance.test/androidx.test.runner.AndroidJUnitRunner
adb logcat -d -s ResonanceQA:I
.\scripts\smoke-emulator.ps1 -Serial $env:ANDROID_SERIAL
adb shell dumpsys meminfo app.resonance
Push-Location server/update-service
python -m pip install -r requirements.txt
python -m unittest -v
Pop-Location
```

## 尚需验证

没有蓝牙、有线拔插、USB DAC、来电、外置盘、Samsung One UI、Pixel 真机、Android 10/14/15 实机、平板、无障碍朗读、120Hz 帧时间、耗电、长时热稳定性数据。真实网络断连、远端元数据命中、Docker 启动、TLS 反代、两端同步和系统安装升级全链路未实测。后端测试用 Flask 测试客户端，应用验证测试用本机安装包，不代表生产服务部署或完成签名升级。
