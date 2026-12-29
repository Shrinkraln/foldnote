# 收支小记 1.6 · 安卓单机版

个人微信流水记录与 Outlook 自寄，Android 8.0（API 26）及以上。使用 Android SDK 35、Java 8 语法、Android 系统控件和 SQLite。微信 ClawBot 文字接入按腾讯公开协议实现，二维码使用 ZXing Core 3.5.3。无需常开电脑、Python 服务、AstrBot 或模型账户。详见[手机设置](Shouzhi-WeChat-Guide.md)、[命令速查](COMMANDS.md)和[更新记录](CHANGELOG.md)。

这是个人定制项目。自寄版仅允许用预设的本人 Outlook 发给同一个邮箱。公开源码默认关闭自寄，自己构建时可按下文绑定本人的邮箱。项目查询固定读取两个公开 GitHub 仓库，见 PublicQueries.java。学习、求职和收支分表保存，仅收支汇总进入报告。

## 一分钟记账

在安卓应用内或已配对的微信 ClawBot 单聊中逐行发出指令。示例将生成一笔草稿，确认后按天查询，再看本月餐饮总额。

```text
o f 9.49 华莱士
y
ls d .v
sum m .c f
```

- 方向使用 `o` 支出、`i` 收入、`r` 退款、`m` 内部划转。
- `cat` 查分类，`help` 看命令。手机点号参数支持 `.v` 详情、`.y` 直接记入、`.c` 分类筛选、`.k` 方向筛选、`.n` 笔数、`.d` 日期和 `.t` 时间。
- 若想取消草稿，发 `cancel`。明确写入的备注保存在本机并可在流水中编辑。微信中的文字会进入微信会话，邮件只含汇总。

## 1.6 的省电设置

日常用 `power eco` 即可。开启安卓系统省电模式后，助手会自动减少锁屏空闲时的收信次数。解锁后仍可快速对话。`power .v` 在本机显示 `saver` 和 `quiet`，分别表示系统省电开关和定时停收设置。

如果希望睡觉时完全暂停新收信，在手机的「助手 → power quiet」选择两个时刻，或在**本机终端**逐行输入下面的命令。示例设置北京时间每晚 23 点至次日 7 点。

```text
power eco
power quiet 2300 0700
power .v
```

- 默认没有停收时段。用 `power quiet` 查询，`power quiet off` 关闭。仅在 `eco` 模式下、已完成配对且手机锁屏或息屏时生效。时段内解锁可继续用，重新锁屏会再次停收。微信无法读取或修改设定的具体时刻。
- 时段内已发出的请求可以结束。超过 10 分钟的指令不会执行，遇到延迟可先查 `pending` 和 `ls d .v`。暂停收信不影响本机记账、支付通知预记或 Outlook 调度。系统休眠、网络故障和厂商后台限制仍可能延迟恢复。
- 所有等待复用原有收信线程。系统省电开关变化、解锁、校时和修改设置会触发重新判断。应用不为这项功能设置闹钟、唤醒锁或额外后台服务。

## 终端与省电

打开应用进入本机终端。屏幕下方固定输入栏和快捷键。使用 `man out`、`man ls`、`status` 和 `power` 查看说明与当前状态。支持 `Tab`、上下方向键、回车、`clear`、`history` 和 `history .c`。微信只接收文字命令，使用原生聊天气泡。详见 [命令速查](COMMANDS.md)。

在「助手」选择收信模式，或在本机和已配对微信中输入 `power` 查看选项。升级保留原有模式，首次使用默认 `eco`。助手只在用户启动后收信，支付通知预记和 Outlook 报告独立运行。

| 命令 | 配对后的行为 |
|---|---|
| `power eco` | 息屏或停留在锁屏页时，通常额外等待 90、180、300 秒。系统省电时改为 300、420 秒 |
| `power sleep` | 息屏和亮着锁屏时都不再发起收信，解锁后恢复。已发出的请求可以完成 |
| `power live` | 保持连续长轮询，不加空闲等待。适合优先考虑响应速度时使用 |
| `power now` | 本机解锁时，临时取消 2 分钟的解锁空闲等待。不启动服务、不切换模式、不另开连接 |
| `power .v` | 查看收信计数、当前状态、空请求和计划等待时间 |

- 在 `eco` 和 `sleep` 下，从本次解锁、最近一条有效私聊或手动加速中较晚的时刻计算空闲时间。未满 2 分钟不加等待，满 2 分钟后多等 8 秒，满 10 分钟后多等 15 秒。判断发生在一次请求完成后。第一条指令可能延迟，收到后即可恢复快速对话。应用不读取前台应用列表、微信界面或其他应用的使用记录。
- `eco` 从最近一次锁屏或息屏与有效对话中较晚的一刻算起。息屏等待从 90 秒开始，满 5 分钟使用 180 秒，满 15 分钟使用 300 秒。系统省电开启时，锁屏空闲未满 15 分钟等 300 秒，满 15 分钟等 420 秒。已设置的停收时段优先，时段外最近处理本人新文字后的 75 秒内不增加息屏等待。锁屏通知短暂亮屏不会重置空闲计时。群聊、其他人和已过滤的重复记账消息不会延长对话时间。
- `sleep` 下，离线或锁屏累计超过 10 分钟的指令可能过期，解锁后先用 `pending` 和 `ls d .v` 核对。助手被系统停止时需手动恢复。没有锁屏页的设备按可交互状态判断。
- 新增的「加速 2 分钟」通知操作仅在已配对且助手在运行时使用。再次锁屏后恢复对应的锁屏策略。命令和通知都不能跳过断网等待、失败退避或快速空响应退避。过期的加速按钮不会重新开启收信。
- 没有默认网络时等待网络回调。配对口令失效后仍未配对，助手在下一次收信前退出。连续失败最多退避 180 秒，连续不足 15 秒的空请求最多退避 30 秒。系统休眠可能延长实际等待时间。
- 计数只在内存中保存，暂停后可看最后一次运行，重启助手时重新计数，解绑或进程退出时清除。只计 getupdates，不计发信、扫码和邮件。没有新增唤醒锁、闹钟、权限、定时落盘或常驻任务。

### 同样息屏 8 小时，收信次数有何变化

测试从北京时间 23:00 开始。模拟已配对、连续息屏、无消息、每次空收信耗时 35 秒，统计次日 07:00 前新发起的请求。可运行 `bash tests/run.sh` 复现。

| 场景 | 请求数 |
|---|---:|
| 普通 `eco`，沿用 1.5 的等待策略 | 89 |
| `eco` 并开启系统省电 | 65 |
| `eco` 并设置 `power quiet 2300 0700` | 0 |
| `sleep` | 0 |

开启系统省电后，本次模拟少发 24 次请求。实际耗电还取决于信号、系统调度和使用习惯。这里没有测量真机电量。

## 构建

在 Linux 或 WSL 安装 JDK 17 或 21、Android SDK platform 35、build-tools 35.0.0 和 zip。使用本目录的命令行脚本构建，无需 Gradle。构建脚本使用 JDK 模块中的 javac 和 jar。

```bash
export ANDROID_SDK_ROOT="$HOME/Android/Sdk"
sha256sum -c libs/checksum.txt
bash build.sh
bash tests/run.sh
```

如需 Outlook 自寄，先在本机将本人 Outlook 主邮箱去除首尾空格并转成小写，然后用以下命令重新构建。它从终端读入地址，避免把地址写入命令历史。只在该次构建中传入校验值。

```bash
read -r -s -p 'Outlook 主邮箱（小写） ' addr
printf '\n'
digest=$(printf '%s' "$addr" | sha256sum | cut -d' ' -f1)
unset addr
OUTLOOK_OWNER_SHA256="$digest" bash build.sh
unset digest
```

`generate-owner.sh` 只接受 64 个小写十六进制字符或空值。未设置时无法登录、自寄或导出邮件草稿，记账和微信仍可使用。邮箱校验值只用于限制发件与收件账户。已有授权与新构建配置不符时，请重新授权。个人构建的 APK 内含该校验值，应妥善保管。旧版提交历史仍包含当时的校验值。

不设置签名参数时输出 build/local/Shouzhi-unsigned.apk。若有自己的签名文件，可将 SIGNING_KEY 和 PASSWORD_FILE 设置为密钥库和权限受限的本地密码文件的绝对路径，密钥和库使用同一密码。再次执行脚本得到已签名的 build/local/Shouzhi.apk。不要把密钥或密码文件放进源码库。

自行签名的包无法直接覆盖本次提供的安装包。若计划自行维护，建议从首次安装起就使用自己的签名，后续保持同一密钥。新的签名哈希可以在「自动化 → 首次注册指南与签名」中复制，记得同步更新微软注册平台。源码和安装包不包含明文邮箱、密码、授权令牌、客户端密钥或签名私钥。

## 代码导航

| 文件 | 职责 |
|---|---|
| Home.java | 界面、系统分享与文件选择、手记、信息提示、授权入口 |
| Ledger.java | 以分为单位的金额计算、微信通知识别、分类与北京时间统计 |
| WeChatFile.java | 限制大小的 XLSX 读取，支持共享字符串、行内字符串、Excel 数字日期 |
| Book.java | 交易标识去重、逐笔匹配、SQLite 事务 |
| Payments.java | 授权后只解析指定微信支付通知 |
| Prefs.java | 本地偏好、Android Keystore 凭据加密 |
| Outlook.java | 系统浏览器 PKCE、核对账户、续期和 Microsoft Graph 发信 |
| Timer.java、Delivery.java | 非精确闹钟、联网任务、恢复与投递处理 |
| Cli.java、Types.java、Journal.java | 点号命令、固定分类码、筛选与草稿入账 |
| Terminal.java、ConsolePanel.java、ConsoleSession.java | 纯文本结果、终端界面、会话内历史与补全 |
| Pace.java、QuietHours.java、LinkWait.java、PollStats.java | 轮询间隔、停收时段、网络与系统事件、会话内收信统计 |
| Desk.java、DeskPanel.java | 本机与微信文字指令，分别保存草稿，确认后执行写入 |
| WeixinLogin.java、Ilink.java | 本人微信扫码、验证、HTTPS 与文本消息收发 |
| BotService.java | 用户启动的前台服务，私聊配对、暂停、已处理消息过滤与断网退避 |
| PublicQueries.java | 可选 GitHub 与 RSS 访问，只有用户单独配置且以「问助手」开头才向 DeepSeek 发送问题 |

## 关键行为

- 数据库从 1 升到 2 仅新增助手表，0 到 9 的旧分类编号保持不变。咖啡编号为 10。新版数据库从 2 升到 3，新增备注和明确指定分类的标记，保留原支出分类。无可靠分类的旧收入与内部划转统一为其他。
- 自动预记仅在授权后查看微信支付相关通知。聊天不使用无障碍、聊天数据库或屏幕抓取。指令和回复经过微信。自动邮件使用 OAuth 2.0 授权码与 PKCE，申请 User.Read、Mail.Send 和 offline_access。
- 微信收发与寄信独立。前台服务只从手机界面启动。重启或强停后需手动恢复助手。邮件使用 AlarmManager 和 JobScheduler，无精确闹钟豁免，实际执行会受网络和省电影响。
- 临时通知、助手手记、微信导出表可能描述同一交易。相近时间匹配属于推断，请保留并核对官方账单。不自动写入通知原文或账单中的商户名称。数据库保留时间、分类、金额、方向、来源、匹配标识和用户主动填写的备注。非财务记录包含用户输入的科目和公司名。
- 重复消息采用事件指纹和事务过滤。已处理消息的指纹在后续命令到来时按 8 天周期清理，微信有效指令最多延迟 10 分钟。先记账后回消息。若回复送达未知，先查最近流水，避免重复提交。

## 第三方依赖

- libs/core-3.5.3.jar 来自 [ZXing Core 3.5.3](https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.3/)。校验值在 libs/checksum.txt。授权说明随应用置于 app/src/main/assets。
- [腾讯开源的微信连接协议](https://github.com/Tencent/openclaw-weixin/blob/main/docs/protocol.md) 用作接口参考。本包自行实现文字客户端，不包含 OpenClaw 或 AstrBot 服务端。

## 测试

- tests/run.sh 对两份虚构样本做 41 项账本断言，另有 175 项命令和分类检查、300 项终端与省电检查。文件由 tests/examples.py 生成，复现生成过程需要 Python、openpyxl、XlsxWriter，直接运行断言不需 Python。两张表包含相同交易，请勿导入自己的真实账本。
- Android 9 模拟器实测覆盖安装、164 项设备断言、23 项界面检查、断网恢复、通知加速、锁屏停收、解锁恢复、系统省电开关切换以及微信、微软模拟收发。测试输出在 tests/results.txt 中。模拟连接在独立测试进程内使用本地 HTTP 响应，没有连接真实账户。
- tests/device 仅用于隔离的 Android 9 空白模拟器。测试会改写模拟器的本地记录和设置，不可在个人手机上运行。设备测试的签名期望值对应本次发布证书。若自行构建，请同步修改 DeviceChecks.java 中的两处签名及回调 URI 期望值。使用自己的同一把测试密钥签署应用与测试包。

```bash
bash tests/device/build-test.sh
adb -e install -r build/local/Shouzhi.apk
adb -e install -r build/instrumentation/check.apk
adb -e shell am instrument -w io.qyh.wxbook.checks/io.qyh.wxbook.DeviceChecks
adb -e shell am instrument -w io.qyh.wxbook.checks/io.qyh.wxbook.ConsoleUi
adb -e shell am instrument -w io.qyh.wxbook.checks/io.qyh.wxbook.WireChecks
```

ConsoleUi 需要无个人参数和流水的初始测试设备，可保留 UpgradeSeed 的单笔测试流水。先执行 DeviceChecks 验证旧设置，再执行 ConsoleUi，后者会切换到 eco。若在单独的 Android 9 模拟器中复测断网和息屏，可用 `bash tests/device/verify-idle.sh` 替代最后一条 WireChecks 命令。该脚本需要初始 Wi-Fi 和移动数据均已开启的模拟器，需要初始关闭系统省电，会切换两种网络、休眠和唤醒屏幕、模拟拔电和切换省电模式。测试后恢复供电与网络。模拟器需支持前台服务并已有应用和配套测试包。锁屏测试使用无密码的滑动锁屏模拟器。关闭滑动锁屏时该项显示 SKIP。

默认 WireChecks 只模拟微信，加上参数 `-e owner <与测试包内校验值相符的虚构邮箱>` 可同时模拟发信。应先在自己的测试构建中将 OUTLOOK_OWNER_SHA256 设为该虚构邮箱的校验值。UpgradeSeed 在 1.0、1.3、1.4 或 1.5 的隔离安装中预置一条 47.35 元的虚构流水。1.3 设为 live，1.4 和 1.5 设为 sleep，供升级验证。测试代码与测试包均未打进交付 APK。

真机需另验微信插件的可用性、扫码和消息收发、通知显示金额、系统息屏调度、本人 Outlook 授权与实际收件。未在 Android 16 真机上验证。签名校验与模拟测试不能代替真机检查。
