# BookScout 自动刷附魔书

BookScout 调用 [Retraining](https://www.curseforge.com/minecraft/mc-mods/retraining) 的刷新功能，按附魔、最低等级和绿宝石价格上限自动筛选附魔书。支持原版及模组附魔。

**[下载最新版本](https://github.com/AzukiRime/BookScout/releases/latest)** · Minecraft 1.21.1 · NeoForge 21.1.248 · Retraining 2.0.0

从发布页下载以 `.jar` 结尾的文件，和 Retraining 一起放进客户端的 `mods` 目录，然后重启游戏。联机时服务器也要装 Retraining 并允许自动刷新。

![选择农夫乐事的背刺附魔，最低 2 级，最多 10 颗绿宝石](docs/picker.png)

## 使用

1. 打开未交易过的图书管理员的交易界面，清空交易栏和鼠标上的物品。
2. 第一次按 C 或点击上方的“选择附魔书”。支持搜索中文名、附魔 ID 和模组 ID。滚轮可以翻页。
3. 点击目标，再点“最低等级”循环切换。选 2 级会匹配 2 级及以上。
4. 在“价格上限（绿宝石）”填入 10，只有符合等级且实际售价不超过 10 颗绿宝石的书才会命中。留空、填 0 或点击“清除限价”即可不限价。点击“保存并开始刷新”，也可以只保存。
5. 之后在交易界面按 C 开始，再按一次停止。关闭交易界面也会停止。已发出的请求仍可能返回一次。
6. 命中时会播放提示音，显示等级、绿宝石价格和刷新次数。请手动交易锁定词条。下次可点上方“选书”换目标。
7. 在“选项 → 控制 → 按键绑定”中搜索“自动刷附魔书”改键。选书记录存于本实例的 config/bookscout.properties。

## 范围

- 价格按两个输入槽实际收取的绿宝石总数计算，包含折扣和涨价。开启限价后会跳过不收绿宝石的交易。旧版本配置默认不限价。
- 从当前世界的附魔注册表读取全部附魔。使用交易结果物品的 minecraft:stored_enchantments 组件和附魔注册 ID 匹配，支持多个附魔同在一本书上。
- 提示是否属于 minecraft:tradeable 标签。实际交易池由游戏、数据包和其他模组决定。自定义交易可能绕过该标签。模组不会改变交易池、生成物品或自动购买。
- 使用 Retraining 自带的发送接口。先检查已有交易，再逐次等待服务端返回，至少间隔 4 游戏刻。单次最多刷新 1000 次。等候 120 游戏刻无响应时停止并要求重开界面。
- 刷新会替换现有交易，无法撤销。已交易的村民不能刷新。

## 本地构建与测试

构建脚本使用 Windows 上已启动过的 PCL 版本实例。需要 JDK 21、Python 3.12、NeoForge 21.1.248、Retraining 2.0.0 和 JEI 的 NeoForge 1.21.1 版。实例目录应包含与目录同名的 JSON 文件及 `mods` 文件夹，并使用上两级目录中的 `libraries` 和 `assets`。

在 PowerShell 中将示例路径改成自己的实例目录，运行以下命令。

```powershell
$env:MC_GAME = 'C:\Games\.minecraft\versions\MyInstance'
python build.py
```

也可以把实例目录写入项目根目录的 `.mc-game` 文件。Git 会忽略该文件。

运行 python test/run.py 会在项目旁的 _bookscout_test 目录启动独立游戏，使用 Retraining、农夫乐事和 JEI，生成新测试世界。仅测试模组将常规附魔交易池限制为农夫乐事的背刺以缩短测试时间。测试代码和测试用数据均不进入发布包。
