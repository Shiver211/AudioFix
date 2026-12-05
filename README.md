# AudioFix

Minecraft 1.12.2 Forge 客户端模组：自动跟随 Windows / macOS 的系统默认音频输出。

将 `audiofix-1.0.0.jar` 放入客户端 `mods` 目录即可，服务端无需安装，不需要 MixinBooter 等额外前置。

```text
Windows：MMDevice 默认多媒体播放端点
macOS：Core Audio 默认输出设备
                  ↓
后台每秒检测，连续两次结果一致
                  ↓
客户端主线程重载 SoundManager
                  ↓
OpenAL 重新打开默认输出
```

- 正常约 1～2 秒检测到切换；声音重载之间至少间隔 5 秒，等待声音初始化完成后再处理下一次切换。
- 设备短暂消失时等待恢复；主菜单、暂停菜单和游戏中均会检测。
- 重载会停止当前声音，音乐、唱片或模组的持续音效可能需要重新触发，不保证无缝续播。
- 使用游戏提供的 JNA 和 OpenAL。macOS Apple Silicon 需要启动器本身提供兼容架构的 Java、JNA 与 LWJGL 原生库。
- 若使用系统的单应用输出覆盖或自定义 OpenAL 固定输出，请将其恢复为跟随默认输出。
- 暂不支持 Linux 和安卓；这些平台上自动检测不会启动。

## 构建

Gradle 运行环境使用 JDK 25，项目沿用模板的 Java 8 编译工具链。

```powershell
.\gradlew.bat build --console=plain
```

```sh
./gradlew build --console=plain
```
