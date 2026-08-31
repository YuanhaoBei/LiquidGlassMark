# LiquidGlassMark

<p align="center">
  <img src="screenshot.jpg" alt="LiquidGlassMark 效果图" width="400"/>
</p>

**LiquidGlassMark** 是一款原生 Android 应用，为照片和 Motion Photo（实况照片）添加液态玻璃风格水印。此README.md没有及时更新，仅供参考，具体请结合源码进行判断。

## 功能特性

- **液态玻璃水印** — 基于 AGSL RuntimeShader 的实时 GPU 渲染，支持折射、色散、模糊和 HDR 风格调色
- **实况照片支持** — 识别并保留小米、vivo、OPPO/一加、Google Pixel 等厂商的 Motion Photo
- **归一化导出** — 将任意已适配的实况照片统一导出为 Google Container 标准格式，最大兼容性
- **两种导出模式** — 仅封面水印（视频无损保留）或全水印（Media3 重编码视频）
- **高度可定制** — 折射、厚度、色散、模糊形状（高斯 / 圆盘 Bokeh）、色调、色温、亮度、对比度、饱和度等
- **多字体多 Logo** — 内置相机品牌 Logo，支持自定义字体导入
- **参数自动保存** — 所有调整实时持久化，重启/换照片不丢失

## 支持的实况格式

| 格式 | 品牌 |
|---|---|
| Google Container | Pixel、vivo X300 系列 |
| Google MicroVideo | 早期 Google 设备 |
| Xiaomi MicroVideo | 小米 / 红米 |
| OPLUS Container | OPPO / 一加 |
| Vivo GainMap Container | vivo X300s、OPPO Reno14 |
| 兜底二进制扫描 | 任意 JPEG + MP4 组合结构 |

## 环境要求

- minSdk 33（Android 13）
- 支持 AGSL RuntimeShader
- Android Studio + AGP 8+

## 构建

`powershell
# 运行全部 JVM 测试
powershell -File scripts/run-tests.ps1

# 构建 Debug APK
powershell -File scripts/build.ps1
`

或直接用 Android Studio 打开 LiquidGlassWatermark/ 目录构建。

## 技术栈

- **UI**: Jetpack Compose（Material 3）
- **渲染**: AGSL RuntimeShader（硬件加速）
- **视频处理**: Media3 Transformer
- **格式解析**: 自研 XMP / JPEG Segment 解析器 + 可插拔 MotionLayoutSpec 架构
- **架构模式**: 策略模式 — 适配新厂商格式仅需新增一个 spec 文件和一行注册代码

## 架构设计

项目采用可插拔的 Spec 模式支持多种实况照片格式：

`
MotionLayoutSpec（接口）
├── match()                     → 格式识别
├── buildUpdatedXmp()           → XMP 重建
├── extractPreVideoPayload()    → GainMap / 厂商尾段提取
└── extractVideoInternalData()  → MP4 uuid box 保留

MotionLayoutRegistry
└── 按优先级排序的 spec 列表（第一个通过验证的匹配生效）
    ├── VivoContainerWithGainMapSpec
    ├── OplusContainerLayoutSpec
    ├── GoogleContainerLayoutSpec
    ├── XiaomiMicroVideoLayoutSpec
    └── GoogleMicroVideoLayoutSpec
`

Reader、Composer、Exporter 均为通用引擎，不包含任何厂商格式判断逻辑。

## 致谢

- [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) — 液态玻璃 AGSL 着色器

## 许可证

本项目仅供个人学习和研究使用。
