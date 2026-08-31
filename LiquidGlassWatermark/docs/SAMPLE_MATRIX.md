# 内部样张矩阵

这份表只记录文件结构、哈希和兼容结论，不用于公开仓库，也不上传私人照片。

| ID | 本地参考 | 来源 | 型号 / 系统 | SHA-256 | 结构 | 结论 |
|---|---|---|---|---|---|---|
| S-001 | `MVIMG/MVIMG_20260607_194824.jpg` | 小米相机原片 | Xiaomi 22081212C；系统版本未记录 | `12FD4BC50C82A993278F3892FACAADB933936BAD4F7555665E8642F000F5CCD1` | Xiaomi MicroVideo，私有反向 offset 与厂商尾部存在 | 已适配：小米路径回归基线 |
| S-002 | `MVIMG_O/IMG20260825195249.jpg` | OnePlus Ace 2 Pro 原片 | Model：OnePlus Ace 2 Pro；系统版本未记录 | `C18E9B6FAB8041CF25F04C1AD8FD1C9BDBEB491AA13883629C47EDCFE74B3184` | OPLUS Container，缺 Primary Length，标准 MP4 后有私有尾部 | 已适配：OPLUS 路径基线 |
| S-003 | `MVIMG_O/IMG20260827004627.jpg` | OnePlus Ace 2 Pro 原片 | Model：OnePlus Ace 2 Pro；系统版本未记录 | `DFFFA3805FA32D66FD1DC21E73BE146C6D7D32506F1948009D7AC2157438FF19` | OPLUS Container，结构与 S-002 同类 | 已适配：确认 S-002 不是孤立样张 |
| S-004 | `MVIMG_Vx300s/IMG_20260827_143306.jpg` | vivo X300s 相机原片 | vivo X300s（文件夹命名推断，型号待确认）；系统版本未记录 | `40B87AF4A86A72706437BDCD9294F6F7A61838A6AA5BF4B86E8E3CFAF32369B1` | Google Container 三段式：Primary 缺 Length + GainMap(320865) + MotionPhoto(4110123)；VCamera 私有字段；视频贴文件尾，MP4 内部末尾有两个 uuid box | 已适配：CONTAINER_WITH_GAINMAP_MISSING_PRIMARY_LENGTH |
| S-005 | `MVIMG_Vx300s/IMG_20260827_160529.jpg` | vivo X300s 相机原片 | 同 S-004 | `5E17390FB3E296CA1B8B105F85292A42E65A180FC54F7314773BE2E18927225D` | 结构与 S-004 完全一致（双样张 diff 全等） | 已适配：确认 S-004 不是孤立样张 |
| S-006 | `MVIMG_Vx300p/IMG_20260823_115749.jpg` | vivo X300 Pro 相机原片 | vivo X300 Pro（文件夹命名推断，型号待确认）；系统版本未记录 | `8428B03FC6F22D58209682F6C80CE307E71A820F8089232BC1A795D1ACCF5BB0` | Google Container 双段式：Primary Length="0"（占位写法）+ MotionPhoto(11314334)；VCamera 私有字段；视频贴文件尾，MP4 内部有 5.9MB uuid box（全水印模式会被 Media3 丢弃） | 已适配：GOOGLE_CONTAINER（Primary 为 0 时回退视频贴文件尾定位） |
| S-007 | `MVIMG_Vx300p/IMG_20260825_232249.jpg` | vivo X300 Pro 相机原片 | 同 S-006 | `1AD810222F504C20F23322B89AA2E79674AAE625133DDD53E423DBEC6E6505B6` | 结构与 S-006 完全一致 | 已适配：确认 S-006 不是孤立样张 |
| S-008 | `MVIMG_opporeno14/IMG_20260709_195321.jpg` | OPPO Reno14 相机原片 | OPPO Reno14（文件夹命名推断，型号待确认）；系统版本未记录 | `F9AB064AF0F077431ABA2BB8100A067E6615535B7D107D202BCF734EDF99A488` | GainMap 三段式 + OPLUS 尾混合：Primary Length="0" + GainMap(150229) + MotionPhoto(3795892)；OpCamera:VideoLength=3794306（MP4 后有 1586B 尾）；hdrgm 声明 | 已适配：CONTAINER_WITH_GAINMAP_MISSING_PRIMARY_LENGTH（GainMap+尾段） |
| S-009 | `MVIMG_opporeno14/IMG20260827153111.jpg` | OPPO Reno14 相机原片 | 同 S-008 | `48F3A57FE5435F53165F69A25C9A066C08EB509F31A30A377D81A3716565CDE0` | 结构与 S-008 同族：Primary Length="0" + GainMap(721047) + MotionPhoto(7587110)；MP4 内部有 635KB 私有 box | 已适配：确认 S-008 不是孤立样张 |

## 新样张必须记录

- 品牌、型号、系统版本、相机版本；
- 获取方式和是否为原始导出；
- 文件大小与 SHA-256；
- JPEG APP1 数量、XMP namespace、关键属性；
- Primary / MotionPhoto 声明；
- MP4 `ftyp` 起点、brand、声明长度；
- 标准 MP4 后是否存在私有数据；
- 当前 Reader 的 status 和 reason；
- 仅封面导出、全部水印导出、微信识别、抖音识别结果。
