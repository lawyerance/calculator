# 简易计算器 · Simple Calculator

一个使用 **Kotlin** 编写的轻量 Android 计算器。界面为原生 Android View 实现，不依赖 Compose 或第三方 UI 库，APK 约 1 MB，可直接安装到 Android 7.0（API 24）及以上设备。

<p>
  <img src="docs/screenshot-portrait.png" width="330" alt="竖屏界面">
  &nbsp;&nbsp;
  <img src="docs/screenshot-landscape.png" width="520" alt="横屏界面">
</p>

## 功能

- 加、减、乘、除四则运算，小数输入与正负号切换
- 百分比、退格、AC 全部清除
- 连续运算与重复按 `=` 重复上一次运算
- 使用 `BigDecimal` 计算，避免 `0.1 + 0.2 = 0.30000000000000004` 之类的浮点误差
- 除以零等异常会显示中文错误提示，输入新数字后自动恢复
- 横竖屏自适应；旋转屏幕或 Activity 重建后自动恢复计算状态
- 长按结果复制到剪贴板，按钮带触感反馈和无障碍描述
- 深色界面、自适应数字字号，大数字自动切换科学计数法

## 直接安装

仓库中已提供构建好的可安装 APK：

```text
dist/simple-calculator.apk
```

使用 ADB 安装：

```bash
adb install -r dist/simple-calculator.apk
```

也可以把 APK 发送到手机，在文件管理器中点击安装，并按系统提示允许“安装未知应用”。

| 项目 | 值 |
| --- | --- |
| 包名 | `com.example.simplecalculator` |
| 版本 | `1.0.0` (`versionCode 1`) |
| 最低系统 | Android 7.0 / API 24 |
| 目标系统 | Android 16 / API 36 |
| SHA-256 | `870c519fe36cb5201d8c4584e90d6fefa71cd8248824bcc798ceee2a3d706809` |

> 该 APK 使用 Android 调试证书签名，适合直接安装体验。发布到应用商店前，请在 `app/build.gradle.kts` 中配置自己的 release 签名。

## 从源码构建

### 环境要求

- JDK 17 或更高版本（本项目使用 JDK 25 验证）
- Android SDK Platform 36、Build-Tools 36.0.0
- 项目自带 Gradle Wrapper 9.8.0，无需单独安装 Gradle

### 配置 SDK

确保 `local.properties` 指向本机 Android SDK：

```properties
sdk.dir=/path/to/Android/Sdk
```

也可以通过 `ANDROID_HOME` / `ANDROID_SDK_ROOT` 环境变量指定。

### 构建安装包

```bash
# 调试包（直接安装，输出 app/build/outputs/apk/debug/app-debug.apk）
./gradlew assembleDebug

# 发布包（未签名，需自行配置签名后分发）
./gradlew assembleRelease
```

安装调试包：

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 运行测试与静态检查

```bash
./gradlew testDebugUnitTest
./gradlew lintDebug
```

当前共 15 个单元测试，覆盖四则运算、小数精度、连续运算、百分比、正负号、重复等号、除零错误、退格、清除和状态恢复；Lint 检查通过（0 error）。

## 项目结构

```text
.
├── app/src/main/
│   ├── kotlin/com/example/simplecalculator/
│   │   ├── MainActivity.kt        # 原生 View 界面、交互、状态保存
│   │   └── CalculatorEngine.kt    # 与 UI 解耦的计算逻辑
│   ├── res/                       # 颜色、主题、图标
│   └── AndroidManifest.xml
├── app/src/test/kotlin/.../CalculatorEngineTest.kt
├── docs/                          # 界面截图
├── dist/simple-calculator.apk     # 已签名、可直接安装的调试包
├── gradle/libs.versions.toml
└── README.md
```

## 设计说明

- **即时运算语义**：与常见手机计算器一致，`2 + 3 × 4 =` 按输入顺序计算为 `20`，而不是数学优先级下的 `14`。
- **百分比上下文**：`200 + 10 % =` 会计算 `200 + 200 × 10%`，结果为 `220`。
- **精度与显示**：内部用高精度 `BigDecimal` 计算，展示时最多保留 15 位有效数字；绝对值过大或过小时使用科学计数法。
- **状态恢复**：通过 `onSaveInstanceState` 保存完整引擎快照，旋转屏幕、切换深色模式等导致的重建不会丢失当前计算。
- **自适应布局**：竖屏为上下布局，横屏切换为左侧显示区、右侧键盘；大屏上限制内容最大宽度，避免按钮过度拉伸。
- **无网络权限**：应用完全离线运行，不需要任何权限。

## 主要依赖

- Kotlin（AGP 9 内置 Kotlin 支持）
- Android Gradle Plugin 9.0.1
- JUnit 4（仅单元测试）

界面使用 Android Framework 原生控件和 `RippleDrawable`，无 AndroidX / Material / Compose 运行时依赖。
