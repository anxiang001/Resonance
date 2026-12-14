# 音频链与兼容性

## 解码与输出

PlaybackService 持有单个 Media3 ExoPlayer 和 MediaSession。MediaController 与通知、系统按键和桌面控制共享队列。平台播放器以 MediaExtractor、MediaMetadataRetriever 和文件头检查补充扫描信息。已为 fLaC 文件头补充 STREAMINFO 位深解析。扩展只在启用 withFfmpeg 的构建中打包。正常播放优先平台解码器，FFmpeg 按 Media3 扩展渲染路径回退。容器仍需通过扫描器及 Media3 解复用。

输出链为解码数据、DefaultAudioSink、PCM 16-bit AudioProcessor、JNI、C++、AudioTrack 和系统路由。浮点输出路径未启用。源文件的 LOSSLESS 和 Hi-Res 判断基于已知编码与源参数。界面单列 AudioTrack 配置，硬件端采样率、位深与最终重采样显示未知。系统音量百分比来自媒体流的离散档位。

## Android 16 x86_64 样本

以下每行来自播放器实际运行，测试条件为进入播放态、播放位置超过 100 ms、PCM 回调帧数增加且无播放错误。不是全曲完整性、主观听感或每种文件变体的认证。为验证扩展，仪器测试显式将第一首的 FFmpeg 优先级调高。生产路径保持平台优先。

| 文件或编码 | 已观察到的路径 | PCM 帧数 |
| --- | --- | ---: |
| FLAC · Petal | FFmpeg Lavc60.3.100 flac | 53248 |
| M4A · AAC | c2.android.aac.decoder | 47104 |
| MP3 | c2.android.mp3.decoder | 46991 |
| FLAC · Beyond the Silence | c2.android.flac.decoder | 47104 |
| OGG · Vorbis | c2.android.vorbis.decoder | 50752 |
| Opus | c2.android.opus.decoder | 51200 |
| AAC · ADTS | c2.android.aac.decoder | 51200 |
| WAV · PCM | PCM 数据通路 | 57600 |

[设备原始记录](evidence/audio.txt) 中两个 FLAC 的扫描字段是 audio/raw，来自早期扫描缓存，实际解码器名称确认 FLAC。当前扫描代码还从文件签名识别 FLAC。不要依据扩展名承诺兼容性。

| 其余格式 | 本版边界 |
| --- | --- |
| MP4 Audio、ALAC、MKA、AMR、AC3、E-AC3、MP2 | 取决于平台、解复用和扩展能力，未验证 |
| WMA、APE / Monkey's Audio、WavPack、AIFF / AIF、TAK、TTA、CAF、AU、SND、Speex、MPC | 未建立完整导入与解码保证，按未支持处理 |
| DXD、RF64、BWF | 仅可能走兼容 PCM 容器，未实测专有变体 |
| DSF、DFF、DSD、DoP、独占 USB DAC | 未实现原生输出或自动转 PCM |
| CUE、内嵌 CUE、M3U、M3U8、PLS、XSPF | 暂无分轨或播放列表导入器 |
| MOD、XM、S3M、IT、MIDI | 暂无 Tracker 或有音色库的合成引擎 |

## 调音

- GEQ 5、10、15、31 段。PEQ 1 至 31 段，支持 PK、LS、HS、LP、HP、BP、NO 和 AP。按采样率跳过超出 Nyquist 的频点。曲线按当前滤波器组的复数传递函数求幅度，不含非线性限幅器。曲线支持拖动和数值输入。
- C++ 双精度 IIR，最多 8 声道，预先分配两套滤波器状态。参数切换时在 20 ms 内混合两条滤波结果。采样块由直接 ByteBuffer 传递，回调不访问文件、数据库或网络。暂停后不刷新频谱。频谱采样窗口 2048 点，显示 36 个对数分布频点的加窗测量，取第一个声道，不能替代校准测量设备。
- 支持前级、立体声宽度、单声道混合、左右平衡、软限幅和已提取 ReplayGain 单曲标签。APO 文本和 AutoEQ 参数预设可导入，GraphicEQ 以对数频率插值映射至 31 段，存在近似误差。没有捆绑未授权耳机测量库。
- 不进行电气级无损直通、低延迟独占或最终硬件位深承诺。遇到没有支持的音轨，服务显示错误并在有下一首时有限次跳过。
