# LUMIX Pad · 松下 S5 一代安卓平板传图与暗房精修软件

面向 **松下 LUMIX DC-S5（一代） + 安卓平板** 设计的专业摄影伴侣工程，采用 **Kotlin + Jetpack Compose + NDK/C++ + OpenGL ES 3.2** 多模块架构。

## 核心架构特性

1. **双模连接（Wi-Fi 边拍边看 + USB-C 极速无损导 RAW）**
   - `core/wifi-tether`：基于松下 `cam.cgi` + UPnP 协议与 Android Wi-Fi 网络绑定，支持外拍现场边按快门边在平板实时监看高清预览图。
   - `core/usb-transfer`：基于 SAF 读取 S5 `PC(Storage)` 双卡槽 `DCIM` 目录，提取 `.RW2` 内嵌预览图秒开图库，2MB 流式分块 + CRC32 校验原子入库，前台服务防息屏断连。
2. **Scene-Referred 16-bit 专业色彩科学与 3D LUT（`core/raw-decoder` + `core/gpu-engine`）**
   - LibRaw NDK 桥接输出 16-bit 线性工作空间（`RGBA16F`），支持物理等价曝光、Bradford LMS 白平衡、Filmic 高光滚落、OKLab 感知均匀色彩空间与胶片色彩密度。
   - 内置标准 `.cube` 解析器，支持 **Panasonic V-Log/V-Gamut CST 编码对齐 + 四面体 3D LUT 插值** 及「仅应用色彩」分离混合。
3. **端云协同精准人像引擎（`core/ai-portrait` + `core/cloud-sync`）**
   - 自动检测收敛为 **MediaPipe 478 点五官识别** 与 **ONNX FaceParsing 精准面部肤色蒙版**（Face Oval 交集 + 扣除眼/眉/唇 + 引导滤波羽化），彻底杜绝背景误识别。
   - OpenGL ES 3.2 64×64 顶点网格实时液化（瘦脸、窄脸、颧骨内推、下颌收紧、下巴微调、去双下巴、大眼、眼距、缩鼻翼、微笑嘴角、唇形）+ 仅作用于肤色蒙版的高低频磨皮。
   - 支持在设置中开启 **联网云端高精识别增强**（仅上传 1024px 代理图，3 秒超时无感降级回端侧，原始 `.RW2` 永不离机）。

## 如何生成可安装的安卓平板 `.apk`

### 方式 A：零本地环境 —— GitHub Actions 一键自动编译 APK（推荐）
1. 在 GitHub 新建仓库并将本工程压缩包解压推送到 `main` 分支。
2. 打开仓库顶部的 **Actions** 页面，运行 **Build LUMIX Pad Android APK** 工作流。
3. 等待约 3–5 分钟构建完成，在工作流底部的 **Artifacts** 中直接下载 `LumixPad-S5-Android-Tablet-APK`，解压后拷贝到安卓平板安装即可。

### 方式 B：本地 Android Studio 编译
1. 使用 **Android Studio Ladybug (2024.2+)** 打开本工程根目录，等待 Gradle 同步完成。
2. （可选启用完整端侧 AI 与 14-bit RAW 解码）：
   - 将 MediaPipe `face_landmarker.task` 与 `face_parsing_bisenet_512.onnx` 放入 `app/src/main/assets/models/`；
   - 将预编译的 Android `libraw.a` 及头文件放入 `core/raw-decoder/src/main/cpp/third_party/libraw/`（未放置时工程仍可正常编译运行）。
3. 点击菜单 `Build -> Build Bundle(s) / APK(s) -> Build APK(s)` 即可在 `app/build/outputs/apk/debug/` 生成安装包。

## 松下 S5 一代推荐机身设置
- **Wi-Fi 边拍边看**：机身开启 Wi-Fi 直连热点，平板连入 S5 热点后在 App 顶部切至「Wi-Fi 边拍边看」点击开启监看。
- **USB-C 无损导 RAW**：使用 USB 3.0+ C-to-C 数据线，在 S5 菜单将 `设置 -> 输入/输出 -> USB -> USB 电源供应` 设为 **OFF**，连接时选择 `PC(Storage)`。
