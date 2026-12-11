# Calculator · 计算器

一个使用 **Kotlin** 编写的轻量 Android 计算器，包含标准计算器、科学计算器、可管理的历史记录和横竖屏自适应界面。界面为原生 Android View 实现，不依赖 Compose 或第三方 UI 库，APK 约 1 MB，可直接安装到 Android 7.0（API 24）及以上设备。

<p>
  <img src="docs/screenshot-standard.png" width="265" alt="标准计算器">
  &nbsp;
  <img src="docs/screenshot-scientific.png" width="265" alt="科学计算器">
  &nbsp;
  <img src="docs/screenshot-history.png" width="265" alt="历史记录">
</p>

## 功能

### 标准计算器

- 加、减、乘、除四则运算，小数输入
- 百分比、正负号（`±`）、退格、AC 全部清除
- 连续运算与重复按 `=` 重复上一次运算
- 使用 `BigDecimal` 计算，避免 `0.1 + 0.2 = 0.30000000000000004` 之类的浮点误差
- 除以零等异常会显示中文错误提示，输入新数字后自动恢复

### 科学计算器

- 表达式计算：支持运算优先级和括号，例如 `2+3×4=14`、`(2+3)×4=20`
- 三角函数 `sin` / `cos` / `tan`，支持 **DEG / RAD** 角度单位切换
- 对数 `ln` / `log`、平方根 `√`、平方 `x²`、幂运算 `xʸ`、倒数 `1/x`
- 常量 `π`、`e`，百分比与小数
- 省略右括号时自动补齐，例如输入 `sin(30` 按 `=` 也能得到 `0.5`
- 角度单位会随应用保存，下次打开仍使用上次的选择

### 历史记录与模式切换

- 左上角历史图标打开历史面板，自动记录每次完成的计算
- 支持勾选/点击选择多个历史记录，一键批量删除
- **双击任意历史记录**，会把该次计算及结果回填到计算器，并自动切换到对应的标准/科学模式
- 历史记录本地持久化（最多保留 100 条），重启应用后仍可查看
- 右上角计算器图标打开模式选择面板，可在标准计算器与科学计算器之间随时切换
- 当前模式、各模式计算状态和历史记录都会在重启或屏幕旋转后恢复
- 横竖屏自适应；长按结果复制到剪贴板，按钮带触感反馈与无障碍描述
- 深色界面、自适应数字字号，大数字自动切换科学计数法

## 直接安装

仓库中已提供构建好的可安装 APK：

```text
dist/calculator.apk
```

使用 ADB 安装：

```bash
adb install -r dist/calculator.apk
```

也可以把 APK 发送到手机，在文件管理器中点击安装，并按系统提示允许“安装未知应用”。

| 项目 | 值 |
| --- | --- |
| 包名 | `com.example.simplecalculator` |
| 版本 | `1.1.0` (`versionCode 2`) |
| 最低系统 | Android 7.0 / API 24 |
| 目标系统 | Android 16 / API 36 |
| SHA-256 | `51f7065f8deb6036ba99eda6762dc9aa6db5cb48de07f3579cc5b6b081c6e3b0` |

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

当前共 **29 个单元测试**（标准计算器 15 个、科学计算器 14 个），覆盖四则运算、小数精度、连续运算、百分比、正负号、重复等号、除零错误、退格、清除、状态恢复、运算优先级、括号、三角函数、对数、幂、隐式乘法、角度单位和定义域错误；Lint 检查通过（0 error）。

## GitHub Actions 自动构建

工作流文件：[`.github/workflows/publish-release-build.yml`](.github/workflows/publish-release-build.yml)

- **手动触发**：进入 Actions → **Publish Release Build** → **Run workflow**，构建完成后在本次运行的 Artifacts 中下载 `calculator-apk`。
- **推送标签触发**：推送形如 `v1.1.0` 的标签时，工作流会构建 APK、上传 Artifact，并自动创建 GitHub Release，将 APK 作为 Release 附件发布。

```bash
git tag v1.1.0
git push origin v1.1.0
```

工作流会安装 JDK 21、Android SDK 36 与 Build-Tools 36.0.0，运行单元测试，然后构建可直接侧载的 debug 签名 APK，并在日志摘要中输出 SHA-256。正式分发前请配置自己的 release 签名。

## 项目结构

```text
.
├── .github/workflows/
│   └── publish-release-build.yml  # 构建、上传 APK 并发布 Release
├── app/src/main/
│   ├── kotlin/com/example/simplecalculator/
│   │   ├── MainActivity.kt              # 界面、历史面板、模式切换与持久化
│   │   ├── CalculatorEngine.kt          # 标准计算引擎
│   │   ├── ScientificCalculatorEngine.kt # 科学计算引擎与表达式解析器
│   │   └── HistoryEntry.kt              # 历史记录与计算器模式模型
│   ├── res/                             # 颜色、主题、图标、文字资源
│   └── AndroidManifest.xml
├── app/src/test/kotlin/.../
│   ├── CalculatorEngineTest.kt
│   └── ScientificCalculatorEngineTest.kt
├── docs/                                # 界面截图
├── dist/calculator.apk           # 已签名、可直接安装的调试包
├── gradle/libs.versions.toml
└── README.md
```

## 设计说明

- **标准模式即时运算**：与常见手机计算器一致，`2 + 3 × 4 =` 按输入顺序计算为 `20`。
- **科学模式表达式运算**：使用递归下降解析器，`2 + 3 × 4 =` 按数学优先级计算为 `14`；支持括号、函数和隐式乘法（如 `2π`）。
- **历史记录**：仅记录按下 `=` 成功完成的计算；本地通过 `SharedPreferences` 保存，最多 100 条。双击记录会恢复表达式、结果、模式及科学模式的角度单位。
- **精度与显示**：标准模式使用高精度 `BigDecimal`；科学模式使用双精度浮点计算并格式化为最多 12 位有效数字。绝对值过大或过小时使用科学计数法。
- **状态恢复**：通过 `onSaveInstanceState` 保存两个计算引擎的完整快照，旋转屏幕或 Activity 重建不会丢失当前计算；历史记录和模式另外持久化到本地。
- **自适应布局**：竖屏为上下布局，横屏切换为左侧显示区、右侧键盘；科学模式使用 7 行 × 5 列键盘，大屏上限制内容最大宽度。
- **无网络权限**：应用完全离线运行，不需要任何权限。

## 主要依赖

- Kotlin（AGP 9 内置 Kotlin 支持）
- Android Gradle Plugin 9.0.1
- JUnit 4（仅单元测试）

界面使用 Android Framework 原生控件和 `RippleDrawable`，无 AndroidX / Material / Compose 运行时依赖。
