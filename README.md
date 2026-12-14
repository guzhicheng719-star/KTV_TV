# K歌TV

<p align="center">
  <a href="https://github.com/guzhicheng719-star/KTV_TV/releases/latest"><img src="https://img.shields.io/github/v/release/guzhicheng719-star/KTV_TV?label=APK&style=flat-square" alt="release"></a>
  <img src="https://img.shields.io/badge/Android-4.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="minSdk">
  <img src="https://img.shields.io/badge/license-MIT-blue?style=flat-square" alt="license">
  <a href="https://github.com/guzhicheng719-star/KTV_TV/releases/latest"><img src="https://img.shields.io/badge/download-APK-ff69b4?style=flat-square" alt="download"></a>
</p>

一台电视 + 一个遥控器就能唱的本地卡拉OK。歌单内置 11011 首（老歌新歌都有），点歌时自动去 B 站找对应伴奏/原唱，直接播放。无第三方依赖，APK 只有 230 KB。

## 下载安装

到 [Releases](https://github.com/guzhicheng719-star/KTV_TV/releases/latest) 下载 `KTV_TV-3.x.apk`，拷到电视/盒子用文件管理器打开安装（允许「安装未知来源应用」）。

电视上装好后，同一 WiFi 下手机扫码或打开 `http://电视IP:8765` 就能点歌。

## 截图

| 播放页 | 扫码点歌 |
|---|---|
| ![播放页](docs/screenshots/play.jpg) | ![二维码](docs/screenshots/qr.jpg) |

> 截图为 v3.2 时期界面，当前版本新增了搜索框与音量滑杆。

## 特性

- **11011 首内置歌单**，分 经典老歌 / 港台金曲 / 流行热歌 / 影视金曲 / 民歌红歌 / 情歌对唱 / 华语经典 / 歌手合集
- **自动找源**：点歌时按「歌名 + 歌手 + 伴奏」搜 B 站，挑清晰度最高的一条，免登录最高 720P
- **原唱 / 伴奏切换**：按模式分别打分，切换时保持播放进度，并保证不会切到同一个视频
- **手机遥控**：同一 WiFi 下扫码或打开 `http://电视IP:8765`，可搜歌、点歌、播放暂停、切歌、调音量
- **缓存**：长按 OK 把当前歌曲存到 `/sdcard/KTV`，之后离线可播
- 无第三方依赖，纯原生 Java + 原生 View

## 遥控器操作

| 位置 | 按键 | 作用 |
|---|---|---|
| 首页 | 上下 | 选歌 |
| 首页 | OK | 播放（长按 = 缓存到 `/sdcard/KTV`） |
| 首页 | 左右 | 切换分类 |
| 首页 | 菜单键 | 进搜索页 |
| 播放页 | OK | 暂停 / 继续 |
| 播放页 | 左右 | 快退 / 快进 10 秒 |
| 播放页 | 上下 | 上一首 / 下一首 |
| 播放页 | 上（焦点）| 移到右上角「伴奏 / 下一首」按钮 |
| 播放页 | 菜单键 | 切换 原唱 / 伴奏 |
| 播放页 | 返回 | 退出播放 |

## 兼容

`minSdk 14`（Android 4.0+），横屏，遥控器操作，Android TV / 电视盒子 / 手机均可。

## 编译

不依赖 Gradle，用 SDK 自带工具直接打包：

```bash
# 需要：JDK 8+、Android SDK build-tools（aapt/d8/apksigner）
./build.sh          # 产物在 out/KTV.apk
```

`build.sh` 里可改 `SDK`、`BT`、`AJAR` 三个路径。

## 实现说明

- `Bili.java`：B 站 wbi 签名（nav → mixin key → md5）、搜索接口、播放地址接口
- `LanServer.java`：内嵌极简 HTTP 服务（ServerSocket），给手机遥控页用
- `QRGen.java`：纯 Java 二维码生成（Version 3 / ECC-M / 字节模式），扫码连遥控
- `MainActivity.java`：全部界面与播放逻辑

## 常见问题

**点歌提示 403 / 拿不到播放地址？**
B 站取流对陌生出口 IP 会限流。换个网络（重启光猫、切手机热点）再试，或者等一会儿。

**老电视点开就闪退？**
3.0 之前在 Android 5.0 上因 `checkSelfPermission` 方法不存在直接崩，3.2 已改为反射调用。如果还闪退，请提供 `adb logcat -b crash` 的输出。

**只有 720P？**
免登录的上限就是 720P。首页「设置」里粘贴登录后的 B 站 Cookie（含 `SESSDATA`），会优先请求 1080P（不是每个视频都有）。

**某首歌搜不到？**
内置歌单来自公开歌单，不保证每首都有对应视频；可以在「搜索」页直接输歌名到 B 站找。

**手机遥控连不上？**
手机和电视必须在同一 WiFi，路由器开了「访客网络 / AP 隔离」会拦。

**伴奏和原唱听起来一样？**
3.2 起按模式分别打分（伴奏模式排除原唱/原版/MV，原唱模式排除伴奏），切换时会跳过解析到同一直链的候选。

## 声明

仅供个人学习与家庭使用。曲库元数据整理自公开歌单，音频视频均由 B 站接口在点歌时实时获取，本项目不存储、不分发任何音视频内容。
