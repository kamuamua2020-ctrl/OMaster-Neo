# OMaster Neo

<p align="center">
  <b>ColorOS 17 视觉重制 · 大师模式调色参数管理工具（Root 版）</b>
</p>

<p align="center">
  <a href="LICENSE">CC BY-NC-SA 4.0</a> ·
  <a href="https://www.coolapk.com/u/26800889">酷安 @KaMuaMua2020</a>
</p>

OMaster Neo 是 [OMaster](https://github.com/iCurrer/OMaster) 的衍生版本，面向 **ColorOS 15/16/17 的 OPPO / 一加 / 真我** 机型，
在保留原版调色参数库的基础上，重做了整套视觉与相机写入链路。

## Neo 版做了什么

### 1. ColorOS 17（COUI-Kit）视觉

接入 [COUI-Kit](https://itoseo.github.io/COUI-Kit/)，底栏、分类按钮、主操作按钮、开关、滑块、列表项、确认弹窗全部换成原厂组件：

- **底栏**：`NavigationBar` 凝光材质（真实背景模糊）+ 拖动预览切页；
- **分类栏**：三个胶囊按钮（选中 = 强调色实心，未选 = 半透明玻璃）；
- **开关**：`Switch` 支持点击与拖动滑块切换；
- **滑条**：悬浮窗透明度改为 1% 步进的隐藏刻度选择条；
- **列表**：关于页分组行改为 `Item`（48dp 行高 / 22dp 图标槽 / 无分隔线）；
- **弹窗**：导入确认走 COUI `Dialog`，主操作取主题填色。

设置 → 外观 → **ColorOS 17 主题** 可一键关闭，关闭后完全回到原版 Glass 风格
（原版 dock / 按钮 / 分类栏 / 开关由 `LegacyGlassDock`、`LegacyGlassButton`、`LegacyHomeTabRow` 提供）。

### 2. Root 写入链路修复

原版在 KernelSU / SukiSU 上「一键导入不能用」，根因是 `su -M -c`（Magisk 专用参数）与
**应用挂载命名空间**：

- 应用进程的 namespace 里看不到 `/data/data/<pkg>` 与 `/data/user/0/<pkg>`；
- 必须走 `su -M`（挂载主命名空间）才能 `stat` / `cp` 相机配置文件。

现在按 `su -M -c` → `su -c` → `su 0 -c` 依次探测并缓存可用形式，
相机文件路径统一用 `/data/user/0/com.oplus.camera/...`。

### 3. 备份 / 恢复改为全套

原来是只收 `key_master_mode_*` 的部分备份；现在**整份 MMKV 全量导出**（键值 Base64），
恢复时整套写回，包含风格表、收藏与其余相机偏好。

### 4. 其他

- 首次使用（相机还没生成大师模式参数）会给出明确引导并自动拉起相机；
- 详情页 / 卡片按钮换成 COUI 玻璃材质，拖动走 COUI 的 `rememberCouiTouchMotion` 动效；
- 应用名改为 **OMaster Neo**。

## 构建

需要 **Android SDK Platform 37.1**（COUI-Kit 17 的 `minCompileSdk`）与 **JDK 17**。

```bash
./gradlew :app:assembleRelease
```

工具链说明（这些是接 COUI-Kit 的硬性要求，不要随意回退）：

| 项 | 值 | 原因 |
| --- | --- | --- |
| Kotlin | 2.4.20（独立 `kotlin.android` 插件） | AGP 9 内置 Kotlin 锁在 2.3.x，读不了 COUI 的元数据 |
| AGP DSL | `android.newDsl=false` | 独立 Kotlin 插件与 AGP 9 新 DSL 不兼容 |
| compileSdk | 37.1（`compileSdkVersion = "android-37.1"`） | COUI `minCompileSdk 37.1` |
| JVM target | 17 | COUI 要求 |
| minSdk | 31（Android 12） | COUI 与 material3 1.5 的下限 |

`gradle.properties` 里 `android.builtInKotlin=false`、`android.newDsl=false` 是必需的。

## 致谢

- 原始项目：[iCurrer/OMaster](https://github.com/iCurrer/OMaster)（原作者 iCurrer / Silas / Luminary）
- ColorOS 17 组件库：[ItosEO/COUI-Kit](https://github.com/ItosEO/COUI-Kit)（MPL-2.0）
- 素材与预设提供者：见应用内「致谢」页

## 许可

沿用上游协议：**CC BY-NC-SA 4.0**（署名 - 非商业性使用 - 相同方式共享）。
禁止商业售卖；二次修改需保留署名并以相同协议开源。
