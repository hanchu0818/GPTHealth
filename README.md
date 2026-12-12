# GPT健康 · GPTHealth

[English](#english) · [下载签名 APK / Releases](https://github.com/hanchu0818/GPTHealth/releases/latest) · [MIT](LICENSE)

Android 上的小米运动健康同步工具和个人加密档案。通过小米云获取本人账号的数据，按授权写入 Android Health Connect。已接入 Health Connect 的应用可以在用户授权后读取支持的指标。

**非官方项目**。与小米、Google 和 OpenAI 无隶属关系。无需电脑常驻、自建服务器或 OpenAI API 密钥。项目不提供医疗诊断。

## 数据流

```mermaid
flowchart TD
  A[小米手环 / Xiaomi Smart Band] --> B[小米运动健康云端 / Mi Fitness Cloud]
  B --> C[GPT健康 / GPTHealth]
  C -->|授权写入 / Write| D[Android Health Connect]
  D -.->|需支持并授权读取 / If available and authorized| E[ChatGPT Health]
  C --> F[本机加密档案 / Encrypted local archive]
```

**压力值仅在本机存档，无法经 Health Connect 自动同步给 ChatGPT。** 如需分享，请先在首页预览，再自行选择接收应用。GPT健康不会直接向 OpenAI 发送数据。

## 功能边界

| 指标 | 手机本地档案 | 写入 Health Connect |
| --- | --- | --- |
| 睡眠 | 睡眠段、分期、清醒次数和可用评分 | 起止时间和可用分期 |
| 心率 | 采样、日均值和范围 | 心率采样 |
| 步数 | 小时汇总 | 步数时段 |
| 活动热量 | 日汇总 | 活动千卡 |
| 压力 | 开启健康详情后记录日汇总、采样与手填值 | 不写入 |

支持按月、季度和年份查看，导出 CSV 日汇总，以及用密码加密备份和恢复。备份与小米账号绑定，合并时优先保留本机已有值。

## 快速开始

1. 使用 Android 9 或以上设备，先在小米运动健康中同步手环并启用云同步，确认系统支持 Health Connect。
2. 从 [Releases](https://github.com/hanchu0818/GPTHealth/releases) 下载签名 APK，核对发布页的 SHA-256 后打开安装。若系统提示，请仅为当前安装来源临时开启安装权限。打开 GPT健康，点击「授权写入健康数据」，按需勾选睡眠、心率、步数与活动热量。若已有其他应用写入相同数据，请先检查是否会重复。
3. 点击「浏览器登录小米账号」，在小米官方页面登录自己的账号。返回应用，按需开启健康详情并点击「立即同步」。
4. 在「个人健康档案」核对日期和数据，在系统 Health Connect 中检查数据来源。如果你的 ChatGPT Health 提供 Health Connect 入口，请另行连接并授权读取。可用性和更新频率取决于第三方服务。

## 同步与统计口径

- 针对小米手环 9 开发，其他设备与地区尚未验证。每个账号首次使用时默认从北京时间当天往前 7 天开始，包含当天，起点会保存。进入「个人健康档案」→「设置起始日期并重新补录」，选择今天或更早的日期并确认。修改起点会重置补录进度，保留已有记录。
- 联网时由 WorkManager 约每 15 分钟调度，可能受省电策略延迟。每轮更新今天和前两天，再检查最多六个历史日。云端缺失的数据无法补造。可以手动重新检查历史。
- 跨午夜睡眠归在醒来当天，最长一段作为主睡眠。百分比按实际睡眠时长计算，分期不足时留空。心率均值是采样算术平均。今天的数据可能尚不完整。
- 同一时间点重复同步会更新记录。若设备修订起止时间，旧记录可能保留。上游接口变化、授权过期及不同来源的重复记录均可能影响结果。

## 常见问题

**首次同步后看不到记录怎么办？** 先确认手环已上传到小米运动健康，再检查 Health Connect 的应用权限，至少允许写入一项。回到首页点击「立即同步」，查看结果。授权过期时请重新登录。

**为什么 ChatGPT 没有显示数据？** 在 Health Connect 里核对来源和记录。若已有记录，请检查接收端是否支持连接和读取对应指标。接收端没有连接入口时，GPT健康无法替它开启。

**为什么历史数据不完整？** 先检查档案顶部的补录进度。若系统限制后台运行，可允许应用后台活动。云端没有提供的分期、采样或历史日会留空。

## 隐私与备份

应用使用非官方小米云接口。登录会话保存在手机，权限范围可能超过所展示的健康指标。请在信任代码后再登录，切勿在 Issue 中提供登录链接、令牌、备份或真实健康记录。

本机按账号分库，使用 Android Keystore 和 AES-256-GCM 加密逐日内容，日期索引和进度存于应用私有目录。退出登录会清除凭证并保留档案。卸载、清除应用数据或换机前，请先使用「加密备份全部」，另行保存 .gpth 文件及密码。恢复时需登录同一账号。备份不包含登录凭证，恢复不会直接写入 Health Connect。CSV 是明文文件，请妥善保管。

## 构建与测试

使用 JDK 17、Android SDK 36、Build Tools 35.0.0。通过 Android Studio 打开项目或在配置好 ANDROID_HOME 后运行以下命令。

```sh
./gradlew testReleaseUnitTest assembleRelease
```

Windows 使用 `gradlew.bat testReleaseUnitTest assembleRelease`。发布构建默认未签名，请自行签名。签名不同无法直接覆盖旧版，卸载前先备份。测试使用模拟数据，未覆盖真实云端、设备密钥和系统权限交互。

## 来源和贡献

基于 [OhiyoX/xiaomi-health-connect-bridge](https://github.com/OhiyoX/xiaomi-health-connect-bridge) 的小米云客户端与睡眠分期逻辑改编。该版本专注于手机端同步和本地归档，没有包含上游的 MCP 服务。参见 [MIT 许可](LICENSE) 和 [来源说明](NOTICE.md)。

欢迎提交脱敏的复现步骤、设备型号、Android 版本与测试用例。涉及数据解析或备份格式的改动，请一并提供回归测试。

## English

GPTHealth is an independent Kotlin app for Android 9+ that imports your Mi Fitness cloud data into Android Health Connect. It is unaffiliated with Xiaomi, Google and OpenAI. No always-on computer, self-hosted server or OpenAI API key is needed. It provides no medical diagnosis.

**What syncs?** The app writes sleep sessions and available stages, heart rate samples, steps and active calories. The local archive also shows sleep onset, wake time, awakenings and available scores. Enable health details to collect stress or enter today's value manually. **Stress cannot sync automatically to ChatGPT through Health Connect.** You can preview and share it manually. The app does not send data directly to OpenAI.

### Installation and permissions

1. Sync your band to Mi Fitness and enable cloud sync. Check that Health Connect is available on the phone.
2. Download the signed APK from [Releases](https://github.com/hanchu0818/GPTHealth/releases), verify its SHA-256 and open it. If required, temporarily enable installation for that source. Back up before changing signing keys or uninstalling.
3. Tap **授权写入健康数据** and grant at least one write permission. Tap **浏览器登录小米账号** and sign in on Xiaomi's website. Return to the app and tap **立即同步**.
4. Check the data source in Health Connect. If ChatGPT Health offers a Health Connect integration for your account, connect it separately and grant read access.
5. Open **个人健康档案** for monthly, quarterly or yearly statistics. Each account starts seven days before first use, inclusive of today, in Beijing time. Use **设置起始日期并重新补录** to choose a different start date up to today. This resets backfill progress and keeps saved records.

### FAQ and limitations

- **Why is sync delayed?** WorkManager schedules a network-dependent check every 15 minutes. Android power management can delay it. Each run refreshes up to three recent dates and checks up to six historical dates. Check Mi Fitness cloud sync, permissions and login status.
- **Missing data in ChatGPT?** Check Health Connect first. Receiving apps control availability, supported fields and refresh intervals. Missing cloud samples cannot be reconstructed.
- **Duplicate entries?** Check other writers and revised session times. Overnight sleep belongs to the wake date. The longest session is the main sleep. The app targets Xiaomi Smart Band 9. Other devices and regions remain unverified. Unofficial Xiaomi endpoints may change.

### Privacy and backups

The Xiaomi session may have wider access than the displayed metrics. Credentials are encrypted on the phone using Android Keystore protection. Daily records use AES-256-GCM per account. Date indexes and progress remain in private app storage. Signing out clears app credentials and retains archives. Manage browser sessions and Health Connect records separately.

CSV exports are plaintext. Before clearing storage, switching devices or uninstalling, use **加密备份全部** and keep the password separate from the .gpth file. Restore with **从备份恢复** under the same Xiaomi account. Local values take precedence. Restoring does not write to Health Connect. Never post login URLs, tokens, health records or backups in issues.

### Build and credits

Use JDK 17, Android SDK 36 and Build Tools 35.0.0. Run `./gradlew testReleaseUnitTest assembleRelease` or `gradlew.bat testReleaseUnitTest assembleRelease` on Windows. The release build is unsigned. CI runs unit tests and builds without signing keys. Tests use synthetic data and do not cover live cloud, device keystore or permission dialogs.

The cloud client and sleep stage logic are adapted from [OhiyoX/xiaomi-health-connect-bridge](https://github.com/OhiyoX/xiaomi-health-connect-bridge). GPTHealth adds a redesigned mobile UI, authorization flow, background sync, local archives, statistics, exports and encrypted backups. See [MIT license](LICENSE) and [protocol references](NOTICE.md).
