<p align="center">
  <img src="app/src/main/res/drawable-nodpi/p2c_launcher.png" width="88" alt="P2C">
</p>
<h1 align="center">P2C · PIVA to ColorOS</h1>
<p align="center">把派威 X35 Pro 放进 ColorOS 设备空间。下拉控制中心，点开卡片就能调节散热。</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/home-dark.png">
    <img src="docs/screenshots/home.png" width="31%" alt="首页：连接散热器、查看读数和切换档位">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/panel-dark.png">
    <img src="docs/screenshots/panel.png" width="31%" alt="控制面板预览：未连接时可以直接扫描">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/lights-dark.png">
    <img src="docs/screenshots/lights.png" width="31%" alt="灯效页：离线预览极光与其他灯效">
  </picture>
</p>
<p align="center"><sub>首页 · 应用内控制面板预览 · 灯效试色　｜　截图来自 0.2.9 离线环境</sub></p>

## 能做什么

- **调散热**：切换静音、节能、极冷、狂暴或智能温控，查看冷端温度、功率和风扇转速。读数来自散热器，未收到时显示「—」。
- **调灯光**：预览 13 种灯效，按模式调整颜色、亮度和速度。没连接时也能试色。
- **自动连接与定时关机**：记住上次连接的散热器，支持通电后自动重连，也可以自定义关机时间。

## 开始使用

当前适配目标为 **ColorOS 16、设备空间 17.1.5 和派威 X35 Pro**。系统卡片需要 Root 和 LSPosed。

1. 安装 P2C，在 LSPosed 中启用模块，勾选「设备空间」`com.heytap.mydevices`。要在控制中心显示风扇图标，再勾选「系统界面」`com.android.systemui`，然后重启手机。
2. 给散热器通电，打开 P2C，点「开始扫描」并允许访问附近设备。连接后，从控制中心点开散热器卡片。
3. 想在退出应用后自动重连，可在 P2C「设置」里开启「自动连接」，再按提示完成「系统唤醒」关联。

<details>
<summary>从源码构建</summary>

准备 JDK 17 和 Android SDK 37，在项目根目录运行 `./gradlew :app:assembleDebug`（Windows 使用 `.\gradlew.bat :app:assembleDebug`）。

生成的安装包位于 `app/build/outputs/apk/debug/app-debug.apk`。

</details>

[架构](docs/ARCHITECTURE.md) · [蓝牙协议](docs/PROTOCOL.md) · [设备空间接入](docs/HOST_INTEGRATION.md) · [第三方声明](NOTICE.md) · [GPL-3.0-only](LICENSE)

P2C 是独立开发的非官方项目，与派威、OPPO 或一加无隶属关系。
