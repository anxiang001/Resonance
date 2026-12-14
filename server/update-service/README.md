# RESONANCE 私有更新与快照服务

这是面向单个管理方的 Flask、SQLite 和本地文件部署方案。Android 只需要 HTTPS 基址和发布清单公钥。服务端只保存公钥。APK 签名证书、发布清单签名密钥、管理员令牌和私服同步令牌各自独立。本项目没有预设可连接的公网实例。

## 部署

1. 在离线签名环境配置 Android 应用签名密钥库，保留独立备份。签名后续版本要沿用同一证书。本版客户端严格比较单签名者，未实现签名轮换。
2. 另外生成 P-256 更新清单私钥，用密码保护并留在签名机上。DER 公钥按 Base64 单行编码。使用 OpenSSL 时可执行下列命令。请在源码目录之外新建专用安全目录，避免覆盖现有文件。

```sh
openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -aes-256-cbc -out manifest.pem
openssl pkey -in manifest.pem -pubout -outform DER -out public.der
openssl base64 -A -in public.der
openssl rand -hex 32
```

3. 将 .env.example 复制为服务器上的 .env，填写 RELEASE_PUBLIC_KEY 和 ADMIN_TOKEN。管理员令牌使用随机高熵字符串，启用同步时再次独立生成 SYNC_TOKEN，留空则关闭同步。限制配置文件读权限。切勿把 .env、签名私钥或生产密钥库打包进 APK、容器镜像或仓库。
4. 在服务目录运行 `docker compose up -d --build`。API 只映射到宿主机回环地址的 8080 端口。数据位于 releases 卷，包括 releases.db 和按摘要命名的 APK。备份时确保数据库与 APK 是同一时间点的快照。
5. 将 Caddyfile 的占位域名替换为已配置 DNS 的自有域名，使用宿主机 Caddy 提供 HTTPS。生产环境建议另限制管理路径的来源，启用日志脱敏、请求限速和磁盘告警。不要暴露 Gunicorn 端口。启动后没有已启用版本时 latest 返回 404。
6. 在 Android 设置中选择检查更新，填写 HTTPS 基址和通过独立可信渠道核对的公钥，选择频道。通知可选，开启后可选启动检查、每天或每周检查。默认手动下载且限制 Wi-Fi。若需要系统安装授权，返回应用后再次点安装会复用下载并再次校验。

## API

所有路径以 /api/v1 开头。发布接口和私服接口使用不同的 Authorization Bearer 令牌。所有版本号和 versionCode 在注册表中全局唯一，包括撤回的版本。

| HTTP | 路径 | 行为 |
| --- | --- | --- |
| GET | /releases/latest?channel=stable | 按 code 降序取最新启用版本，可切换 beta |
| GET | /releases?channel=beta | 最近 100 个启用发布的签名信封数组 |
| GET | /releases/{version} | 单版本信封，未启用或不存在返回 404 |
| GET | /releases/{version}/download | APK 文件，支持 Range 与 206 响应 |
| POST | /admin/releases | 管理员 multipart，manifest 为 JSON 字符串，apk 为文件。成功 201，重复 409，文件摘要或长度错误 422 |
| PATCH | /admin/releases/{version} | 管理员 JSON 请求体 `{"enabled":false}` 撤回，true 恢复。成功 204 |
| GET | /sync | 同步令牌认证，返回加密二进制及 X-Revision。无备份时 404 |
| PUT | /sync | 同步令牌认证，提交加密数据及预期 X-Revision，首次用 0。版本冲突 409，成功返回 revision |

信封包含 payload 和 signature，均是标准 Base64。payload 解码后为 UTF-8 JSON。signature 是对原始 payload 字节进行 SHA256withECDSA 的 DER 签名。客户端直接验签，不重新序列化。清单字段如下。

| 字段 | 意义 |
| --- | --- |
| package、version、code | 固定包名 app.resonance，版本号与递增整数版本码 |
| minSdk、minCode | Android 最低版本与最低兼容旧版本码 |
| channel、notes | stable 或 beta，更新说明 |
| size、sha256、certificate | APK 字节数、文件 SHA-256、签名证书 DER 的 SHA-256，摘要均为小写十六进制 |

服务验证清单签名、字段、大小和文件摘要。APK 身份由发布工具中的 aapt 与 apksigner 及客户端 PackageManager 核验。客户端只安装版本码更高、包名一致、版本一致、与已安装应用证书一致的包。用户可关闭弹层稍后检查，下载中断后可重新点击续传。服务端最大 APK 256 MiB，快照 16 MiB。客户端默认禁止明文传输，不执行静默安装。

## 发布

在签名机安装 Python 3.11+ 和 requirements.txt 所列依赖，设置 JDK、Android SDK 与 BUILD_TOOLS（包含 aapt 和 apksigner 的目录），以及以下外部变量。

- RESONANCE_KEYSTORE、RESONANCE_STORE_PASSWORD、RESONANCE_KEY_ALIAS、RESONANCE_KEY_PASSWORD 控制 Android 正式签名。
- MANIFEST_KEY 指向加密 PEM，密码由交互提示或签名机的 MANIFEST_PASSWORD 提供。
- 仅显式上传时配置 RELEASE_URL 和 ADMIN_TOKEN。RELEASE_URL 为 HTTPS 服务根地址。

从项目根目录运行以下命令。默认只构建签名包和同名 JSON 清单。确认分发条件满足且获授权后可追加 -Upload。脚本默认使用平台解码器。后续发布请增大 Code，版本名称使用三段数字或附加 -betaN。

```powershell
.\scripts\release.ps1 -Code 1 -Version 0.0.1 -Notes .\docs\CHANGELOG.md -Channel stable
```

本地回归使用 `python -m unittest -v`，输入默认为项目中 app-debug.apk，可用 TEST_APK 指定路径。测试会为临时目录生成内存密钥和随机令牌，使用 Flask 测试客户端，不触及生产数据。已通过该流程，当前环境未运行 Docker 和公网端到端测试。
