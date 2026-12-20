# SkySuite (v1.2)
> 原名 / Formerly: **SkyBlock+ (SkyBlockPlus)** — 升级为 SkySuite，自动迁移旧版 `plugins/SkyBlockPlus/` 数据目录，完全兼容既有指令、权限与存档。

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![Paper](https://img.shields.io/badge/Paper-26.3-brightgreen.svg)](https://papermc.io/)
[![Java](https://img.shields.io/badge/Java-25-orange.svg)](https://adoptium.net/)

一体化的 Paper **26.3** 空岛综合插件，集成 **空岛核心 / 单方块 / 科技工业 (SkyTech) / 离线登录与 QQ 群绑定 / 主城与原生 NPC / PvP 竞技场 / 资源世界 / 盲盒抽奖 / RPG 技能 / 自定义附魔 / 市场与拍卖 / 安全交易 / 称号系统 / 实时后台配置 GUI**。内置 **简体中文 (`zh_CN`) & English (`en`)** 双语界面，采用 **SQLite** 零配置持久化，**无需硬依赖其他插件**即可直接运行（可选兼容 Vault / Essentials / PlaceholderAPI）。

An all-in-one SkyBlock plugin for **Paper 26.3 (Java 25)** combining SkyBlock Islands, OneBlock, SkyTech Machinery, Auth + Offline QQ Binding, Lobby & Native NPCs, PvP Arena, Weekly Resource World, Animated Crates, RPG Skills, Custom Enchants, Market/Auction/Trade, Titles, and a live Admin Config GUI — bilingual (`zh_CN` & `en`), backed by SQLite, with zero required external dependencies.

---

## 核心特性 / Key Features

- **极简双语 54 格箱子 GUI / Minimalist Bilingual 54-Slot GUI**
  - 按 `Shift + F`、输入 `/menu` / `/is`，或右键进服自动发放的 **空岛菜单指南针** 即可打开一体化主菜单（含新手欢迎引导、成员在线头像一键邀请、拍卖行一键快速上架），支持动态自动识别玩家客户端语言 (`zh_CN` / `en`)，且全指令支持多级 Tab 自动补全。
- **完整空岛系统 / Full SkyBlock Core**
  - 支持最多拥有 **2 座岛屿**（随时切换主岛）、入岛申请与审批、`/visit` 访客系统。
  - **严格访客隔离**：未加入或未获得信任的访客进入他人岛屿后，除移动外禁止挖掘、放置、交互、丢弃/拾取、攻击、投掷与乘坐等任何操作。
  - **4 种预设模板**：经典橡树岛 (`CLASSIC_OAK`)、单方块 (`ONE_BLOCK`，6 阶段演进)、随机方块空岛 (`RANDOM_BLOCK`)、九选一随机空岛 (`NINE_SELECT_ONE`，3×3 选一挖其余 8 格重刷)。
  - **三维度边界与进阶**：主世界 / 下界 / 末地均启用初始 `64×64`（半径 `32`）独立世界边界；升级边界可同步扩展；岛屿等级 `> 100` 解锁岛屿下界；等级 `> 200` 可免费领取 `12` 个末地传送门框架。
  - 支持水晶直接升级岛屿等级、方块价值重算、岛屿银行、共享仓库、旗帜权限、助推器、生物群系切换、岛屿任务、传送点与排行榜。
- **SkyTech 科技工坊 / Curated SkyTech**
  - 内置 37 项科技物品与机器（筛选机、洗矿机、冶炼炉、造石机、自动刷石机、区块漏斗、自动售卖箱、出售魔杖、背包、喷气背包、传送电梯、GPS、太阳能发电机等），自带引导书 `/skytech` 与研究解锁体系。
- **离线验证与 QQ 群绑定 / Auth & Offline QQ Binding**
  - 内置 `/register`、`/login`、`/changepassword` 密码登录与同 IP 会话恢复。
  - 针对离线账号内置 **OneBot v11** HTTP Webhook (`127.0.0.1:28080/onebot/event`，兼容 NapCatQQ / Lagrange.OneBot / LLOneBot)，默认 QQ 群 `1139200529`，支持在群内发送 `绑定 <6位验证码>` 或直接发送 `6位验证码` 绑定，并支持 `GET` 探活、详细调试日志与 `/is qq status` / `/is qq test` / `/is qq approve`；OP 管理员自动跳过绑定，并可通过 `/is qq`（或在 `/sb config` 入口）打开 QQ 绑定管理 UI。
- **主城、原生村民 NPC 与 PvP 竞技场 / Lobby, Native NPCs & PvP Arena**
  - 首次启动自动在主城世界预设生成美化主城（附带 4 名引导 NPC），并在独立虚空维度 `skyblock_pvp` 中生成受全面防破坏保护的圆形 PvP 竞技场；默认重生点锁定主城（玩家设置的床与重生锚可覆盖）；也支持 `/sb buildlobby` 与 `/sb buildpvp` 手动重建。
  - 玩家可通过 `/is pvp` 快速前往竞技场，击杀可获得金币与水晶奖励（带冷却防刷与死亡保留物品开关）。
- **扩展玩法与运维 / Extended Progression, Ops & Performance**
  - **每周资源世界**（默认岛屿等级 `> 50` 准入，自动定时重置）
  - **盲盒抽奖**（Lobby 动画抽奖箱）
  - **RPG 技能**（采矿、伐木、耕种、战斗、垂钓 5 项技能与被动增益）
  - **20 种自定义附魔**（GUI 消耗金币与水晶附魔，含高阶战斗/挖矿/防御附魔）
  - **安全交易与经济**（`/trade` 双向锁定交易 GUI、系统回收市场、玩家拍卖行、每日签到、称号系统、基础实用工具 `/is fly|heal|feed|wb|ec|trash|spawn|back`）
  - **数据自动备份与性能优化**：内置 SQLite 自动/手动备份（`/is backup`，支持 `VACUUM INTO` 热备份与保留数限制）、掉落物定时清理（`/is clearlag`，自动保护科技与附魔/命名物品）、区块刷怪上限、挂机防踢（默认无操作 `> 15` 分钟自动移出且防挂机水池），以及主城/PVP 虚空掉线拉回、公平竞技套件与连杀榜 (`/is pvp top`)。
- **管理员实时配置界面 / Admin Live Config GUI**
  - 输入 `/sb config`（或在主菜单顶部打开）即可在线调整开关与数值并实时写回 `config.yml`。

---

## 指令与权限 / Commands & Permissions

| 指令 / Command | 别名 / Aliases | 说明 / Description | 默认权限 / Default |
|---|---|---|---|
| `/skyblock` | `is`, `island`, `sb`, `sbp`, `skysuite` | 打开空岛面板与子命令 (`pvp`, `config`, `qq`, `buildlobby`, `buildpvp`, `crate` 等) | 普通功能全员可用 / 管理子命令 `op` |
| `/menu` | `sbmenu`, `hub` | 打开 SkySuite 主菜单、语言切换或配置重载 | 全员可用 / `reload` 需 `op` |
| `/skytech` | `sf`, `tech`, `slimefun` | 打开 SkyTech 科技图鉴或给予物品 | 图鉴全员可用 / `give` 需 `op` |
| `/visit [玩家\|岛名]` | `v` | 拜访开放访问的空岛 | 全员可用 (`true`) |
| `/trade <玩家\|accept>` | `tr` | 与其他玩家发起或接受安全交易 | 全员可用 (`true`) |
| `/login <密码>` | `l` | 登录账号 | 全员可用 (`true`) |
| `/register <密码> <确认密码>` | `reg` | 注册账号 | 全员可用 (`true`) |
| `/changepassword <旧密码> <新密码>` | `changepw`, `cpw` | 修改账号密码 | 全员可用 (`true`) |

- 权限节点：`skyblockplus.player` (`true`)、`skyblockplus.fly` (`true`)、`skyblockplus.heal` (`true`)、`skyblockplus.workbench` (`true`)、`skyblockplus.admin` (`op`)。

---

## 安装与构建 / Installation & Build

### 直接使用 / Server Installation
1. 前往 [Releases](https://github.com/Luo-Jacob/SkySuite/releases) 下载最新 `SkySuite-1.2.0-26.3.jar`。
2. 放入 **Paper 26.3**（Java 25）服务端的 `plugins/` 目录。
3. 启动服务端，按需编辑 `plugins/SkySuite/config.yml`（或使用游戏内 `/sb config` 实时调整）。旧版 `plugins/SkyBlockPlus/` 会自动迁移。
4. 首次启动会自动在主世界预设构建主城与 PvP 竞技场并同步出生点；如需自定义位置，可使用 `/sb buildlobby` 与 `/sb buildpvp` 重新生成。

### 源码构建 / Build from Source
需要 **JDK 25**：

```powershell
$env:JAVA_HOME = "C:\Path\To\jdk-25"
.\gradlew.bat clean test build --no-daemon
```

编译产物位于 `build/libs/SkySuite-1.2.0-26.3.jar`。

---

## 开源协议 / License

本项目基于 **GNU General Public License v3.0 (GPL-3.0)** 开源，详见 [LICENSE](LICENSE)。
