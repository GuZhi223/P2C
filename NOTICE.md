# P2C · 许可与致谢

Copyright (C) 2026 GuZhi223 and P2C contributors

P2C 的原创代码按 [GNU General Public License 第 3 版](LICENSE)（`GPL-3.0-only`）发布。第三方组件保留各自的版权和许可。

## 构建工具与依赖

| 组件 | 用途 |
| --- | --- |
| Gradle Wrapper 9.8.0 | 仓库中的构建启动脚本与 JAR，见 [Gradle 许可](docs/gradle/LICENSE) 与 [声明](docs/gradle/NOTICE) |
| Android Gradle Plugin 9.4.1、Kotlin Compose Compiler 2.4.20 | 编译 Android 应用及 Compose 界面 |
| AndroidX Activity Compose 1.13.0、[MIUIX](https://github.com/compose-miuix-ui/miuix) 0.9.2 | 应用界面 |
| Xposed API 82 | 仅用于编译，运行时由框架提供 |
| JUnit 4.13.2 | 本地单元测试 |

依赖版本以 [app/build.gradle](app/build.gradle) 为准。除 Gradle Wrapper 外，上述组件由构建工具解析，未将它们的源码或二进制包直接收入仓库。

## 参考项目

感谢 [Miband-OPlusBridge](https://github.com/MiaM1ku/Miband-OPlusBridge)、[ColorOS-Panel-For-OriG-in](https://github.com/gedo123/ColorOS-Panel-For-OriG-in)、[HuaweiPods-ColorOS](https://github.com/ByteJuno/HuaweiPods-ColorOS)、[ColdFront](https://github.com/wxmyyds/ColdFront)、[XModeEnabler](https://github.com/huoxingrNaNa/XModeEnabler) 和 [KernelSU](https://github.com/tiann/KernelSU) 提供的实现思路。P2C 独立实现设备控制与系统接入，未合并这些项目的源文件。

派威、OPPO、一加和 ColorOS 等名称仅用于说明兼容性。仓库不含厂商 APK、反编译产物或官方商品图。项目插图与图标的用途见[素材说明](docs/VISUAL_ASSETS.md)。
