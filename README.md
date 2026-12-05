# GPS Recorder

带时间与 GPS 水印的 Android 相机，同时也是一个 GPS 轨迹记录器，基于 Kotlin + Jetpack Compose + CameraX 开发。

## 下载

[下载最新 APK](https://github.com/DaBao-Lee/GPS-Recorder/releases/latest/download/GPS-Recorder-1.0.apk) · [所有版本](https://github.com/DaBao-Lee/GPS-Recorder/releases)

需要 Android 8.0（API 26）及以上，首次启动请授予相机、麦克风、定位与通知权限。

## 功能

- **拍照**：拍摄时把时间戳和坐标水印直接烧录进 JPEG，并写入 EXIF（时间、GPS 经纬度与海拔）
- **录像**：录制时实时叠加水印；停止后将视频 remux 为 MP4 并注入定位信息，保持画面方向
- **GPS 记录**：前台服务持续采集轨迹，切到后台或锁屏后仍会继续记录
- **三档清晰度**：照片 高 / 中 / 低（2684×2016、1920×1440、1280×960）；视频 1080P / 720P / 480P（约 8 / 5 / 2.5 Mbps）
- **JSON 旁车文件**：可选为每张照片、每段视频生成同名 JSON；GPS 记录直接保存轨迹 JSON
- **双坐标**：JSON 同时包含 WGS-84 与 GCJ-02（火星坐标）

所有文件统一保存到 `Download/GPS Recorder`。Android 10 及以上通过 MediaStore.Downloads 写入，更低版本直接写入 Downloads 目录。

## 文件命名

| 类型 | 示例 |
| --- | --- |
| 照片 | `IMG_20261204_103817.jpg` |
| 视频 | `VID_20261204_103817.mp4` |
| GPS 记录 | `GPS_20261204_103817.json` |

## JSON 格式

GPS 记录示例（视频 JSON 结构相同，`type` 为 `video`）：

```json
{
  "type": "gps_record",
  "file": "GPS_20261204_103817.json",
  "started_at": "2026-12-04T10:38:17+08:00",
  "started_at_ms": 1796371097000,
  "ended_at_ms": 1796371157000,
  "duration_ms": 60000,
  "point_count": 60,
  "gps_track": [
    {
      "offset_ms": 0,
      "utc_ms": 1796371097000,
      "latitude": 30.123456,
      "longitude": 120.123456,
      "gcj02_latitude": 30.121200,
      "gcj02_longitude": 120.127500,
      "altitude_m": 12.3,
      "accuracy_m": 8.0,
      "speed_mps": 0.0,
      "bearing_deg": 0.0,
      "provider": "gps",
      "age_ms": 10
    }
  ]
}
```

照片 JSON 额外包含拍摄参数，位置字段同样同时提供 WGS-84 与 GCJ-02。

## 构建

要求：

- Android Studio（使用自带的 JBR 21 或 JDK 21）
- Android SDK：compileSdk / targetSdk 36，minSdk 26
- 首次构建前在 `local.properties` 中配置 `sdk.dir`

```bash
./gradlew assembleDebug
```

生成的 APK 位于 `app/build/outputs/apk/debug/`。

依赖仓库优先使用阿里云镜像，命中不了会回落到官方仓库（见 `settings.gradle.kts`）。

## 项目结构

```
app/src/main/java/com/gpscamera/app/
├── camera/    CameraX 绑定与清晰度档位
├── gps/       GPS 记录前台服务与状态
├── location/  定位采集与快照
├── media/     水印文本、EXIF、MP4 remux、MediaStore 落盘与 JSON
├── overlay/   照片与视频水印绘制
└── ui/        Compose 界面（照片 / 视频 / GPS 记录）
```

## 说明

- 需要真机运行（依赖相机与 GPS 硬件）
- 水印与 EXIF 中保存的是 WGS-84 原始坐标，JSON 中额外给出 GCJ-02 坐标
