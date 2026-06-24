<p align="center">
  <img src="app/src/main/res/drawable-nodpi/lab_mark.png" width="128" height="128" alt="Lab logo">
</p>

<h1 align="center">Lab | 扶摇</h1>

<p align="center">
  Kotlin 与 Jetpack Compose 编写的原生 Android AI Agent 应用。
</p>

<p align="center">
  <a href="README.md">English</a> ·
  <a href="#核心功能">核心功能</a> ·
  <a href="#构建">构建</a> ·
  <a href="#开源协议">开源协议</a>
</p>

<p align="center">
  <table>
    <tr>
      <td><img src="public/welcome.jpg" width="280" alt="欢迎页"></td>
      <td><img src="public/agentmode.jpg" width="280" alt="Agent 模式"></td>
      <td><img src="public/chat.jpg" width="280" alt="聊天"></td>
      <td><img src="public/research.jpg" width="280" alt="研究"></td>
    </tr>
  </table>
</p>

## 核心功能

- Kotlin 与 Jetpack Compose 原生 Android 界面。
- 支持 OpenAI 兼容接口、Anthropic、Gemini、Grok、本地模型路由。
- 支持 MCP、Agent Skills、网页工具、文件工具、SSH/FTP 工具、计划任务。
- 可选接入 Termux、Shizuku、Root，用于本机自动化。
- 使用 DataStore 与 YAML 保存本地设置、会话状态和扩展配置。

<p align="center">
  <table>
    <tr>
      <td><img src="public/input_bar.jpg" width="280" alt="输入栏"></td>
      <td><img src="public/tool_execution.jpg" width="280" alt="工具执行"></td>
      <td><img src="public/msg_options.jpg" width="280" alt="消息选项"></td>
    </tr>
  </table>
</p>

## 环境要求

- Android Studio 稳定版。
- JDK 21。
- Android SDK Platform 37.0 与 Build Tools 37.0.0。
- Android 12 或更高版本设备/模拟器。

## 构建

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Debug APK 输出位置：

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 安装

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

打开 Lab 后按首次启动引导完成配置。

## 目录结构

```text
app/src/main/java/lab/app/data      核心数据、路由、工具、运行时逻辑
app/src/main/java/lab/app/ui        Compose 界面与页面
app/src/main/java/lab/app/runtime   Android 运行时服务
app/src/test/java/lab/app           单元测试
public                              README 截图
```

## 贡献

欢迎提交 Issue 和 Pull Request。请保持改动小、直白、可读，并执行上面的构建命令验证。

## 开源协议

GPL-3.0。详见 [LICENSE](LICENSE)。