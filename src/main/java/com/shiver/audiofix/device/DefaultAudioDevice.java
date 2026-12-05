package com.shiver.audiofix.device;

/** null 表示系统当前没有默认播放设备；查询错误通过异常报告。 */
public interface DefaultAudioDevice {
    String readId();
}
