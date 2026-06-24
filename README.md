<p align="center">
  <img src="app/src/main/res/drawable-nodpi/lab_mark.png" width="128" height="128" alt="Lab logo">
</p>

<h1 align="center">Lab</h1>

<p align="center">
  Native Android AI agent app built with Kotlin and Jetpack Compose.
</p>

<p align="center">
  <a href="README.zh-CN.md">中文</a> ·
  <a href="#features">Features</a> ·
  <a href="#build">Build</a> ·
  <a href="#license">License</a>
</p>

<p align="center">
  <table>
    <tr>
      <td><img src="public/welcome.jpg" width="280" alt="Welcome"></td>
      <td><img src="public/agentmode.jpg" width="280" alt="Agent mode"></td>
      <td><img src="public/chat.jpg" width="280" alt="Chat"></td>
      <td><img src="public/research.jpg" width="280" alt="Research"></td>
    </tr>
  </table>
</p>

## Features

- Native Android UI with Kotlin and Jetpack Compose.
- OpenAI-compatible, Anthropic, Gemini, Grok, and local model routing.
- MCP, Agent Skills, web tools, file tools, SSH/FTP tools, and scheduled tasks.
- Optional Termux, Shizuku, and root integrations for local automation.
- Local settings, chat state, and extension configuration through DataStore and YAML.

<p align="center">
  <table>
    <tr>
      <td><img src="public/input_bar.jpg" width="280" alt="Input bar"></td>
      <td><img src="public/tool_execution.jpg" width="280" alt="Tool execution"></td>
      <td><img src="public/msg_options.jpg" width="280" alt="Message options"></td>
    </tr>
  </table>
</p>

## Requirements

- Android Studio stable release.
- JDK 21.
- Android SDK Platform 37.0 and Build Tools 37.0.0.
- Android 12 or later on device or emulator.

## Build

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Debug APK output:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Install

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Open Lab on the device and finish the first-run setup.

## Project layout

```text
app/src/main/java/lab/app/data      Core data, routing, tools, runtime logic
app/src/main/java/lab/app/ui        Compose UI and screens
app/src/main/java/lab/app/runtime   Android runtime services
app/src/test/java/lab/app           Unit tests
public                              README screenshots
```

## Contributing

Issues and pull requests are welcome. Keep changes small, readable, and verified with the build command above.

## License

GPL-3.0. See [LICENSE](LICENSE).