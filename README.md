# Sinmai Touch

手机端 APK：在 Artemis 画面上盖一层透明多点触控层，把手指位置映射成 maimai 的 34 个触摸分区，用 UDP 发给电脑；电脑端 `pc/maibridge.py` 把它变成游戏认的 COM3 触摸板。视频仍由 Artemis/Apollo 负责。

## 一、出 APK（不用装 Android Studio）
1. 在 GitHub 新建一个仓库，把本文件夹里的内容全部传上去（要包含 `.github/workflows/build.yml`；网页上传若漏了隐藏文件夹，就“Add file → Create new file”，文件名填 `.github/workflows/build.yml` 再粘贴内容）。
2. 打开仓库的 Actions 页，等 `build-apk` 跑完（约 3–5 分钟），在运行详情最下面的 Artifacts 里下载 `sinmai-touch-apk`，解压得到 `app-debug.apk`，装到手机。
   也可以用 Android Studio 直接打开本文件夹，Build → Build APK。

## 二、电脑端
1. 装 com0com 2.2.2.0，建虚拟对：`setupc.exe install PortName=COM3 PortName=COM23`（COM3 原来被占用就先在设备管理器卸掉）。
2. 游戏的 `mai2.ini`，`[AM]` 段设 `DummyTouchPanel=0`。
3. `pip install pyserial`，然后 `python maibridge.py`。Windows 防火墙弹窗选“允许专用网络”。
   先不接游戏想测手机连通：`python maibridge.py --dry`，手机上摸哪个分区，电脑就打印哪个。

## 三、手机端
1. 打开 App，填电脑 IP（端口默认 39001），点“开启悬浮触控”，授权“显示在其他应用上层”。
2. 勾“校准模式”，切到 Artemis：单指拖动、双指缩放黄色圆圈，贴合游戏里的圆形区域。回 App 取消校准。
3. Artemis 里照常串流，触摸由悬浮层接管。

## 已知不确定
- D、E 区的位置是按记忆摆的，改 `Zones.java` 顶部的 `R_A/R_B/R_D/R_E` 即可；游戏里触摸点位不对就告诉作者。
- 若游戏提示触摸板异常，试 `python maibridge.py --echo-all`。
