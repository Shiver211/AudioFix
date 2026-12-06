# AudioFix

Minecraft 1.12.2 Forge 客户端模组：自动跟随 Windows / macOS 的系统默认音频输出，也可在声音设置中指定设备。

```text
选项 → 音乐和声音 → 输出设备
点击循环：跟随系统默认 → 设备 A → 设备 B → … → 跟随系统默认
选择后立即重载声音，自动保存到 config/audiofix/audio.cfg
指定设备断开 → 暂用系统默认；重新连接 → 恢复指定设备
```

```text
Windows x64 音频库缓存：config/audiofix/natives/openal-soft-1.25.2/win64
首次启动从模组解压，后续启动复用缓存
```

```text
Windows：MMDevice 默认多媒体播放端点
macOS：Core Audio 默认输出设备
                  ↓
后台每秒检测，连续两次结果一致
                  ↓
客户端主线程重载 SoundManager
                  ↓
OpenAL 重新打开所选输出
```

- 正常约 1～2 秒检测到切换；自动声音重载之间至少间隔 5 秒，手动选择不受此冷却限制。
- 设备短暂消失时等待恢复；主菜单、暂停菜单和游戏中均会检测。
- 重载会停止当前声音，音乐、唱片或模组的持续音效可能需要重新触发，不保证无缝续播。
- 使用游戏提供的 JNA 和 LWJGL。macOS Apple Silicon 需要启动器本身提供兼容架构的 Java、JNA 与 LWJGL 原生库。
- 若使用系统的单应用输出覆盖或自定义 OpenAL 固定输出，请将其恢复为跟随默认输出。
- 暂不支持 Linux 和安卓；这些平台上自动检测不会启动。
- 兼容 Music Triggers，背景音乐会同步切换输出并保留曲目进度，切换时可能短暂断音。
- Music Triggers 打开新设备失败时，每隔 500 毫秒重试，包含首次共尝试 3 次；期间保留原输出，换目标或关闭输出会取消旧重试。

## 构建

```powershell
.\gradlew.bat build --console=plain
```

```sh
./gradlew build --console=plain
```
