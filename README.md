# image-skija-demo 

这是一个“模板底图 + 多图层贴图 + 富文本(轻量标记)”的最小可跑 Demo。

## 1) 构建
要求：JDK 17 + Maven

```bash
mvn -DskipTests package

mvn -U -DskipTests clean package
```

输出：`target/image-skija-demo-1.0.2.jar`（已包含依赖，直接运行）

## 2) 运行
```bash
java -jar ./target/image-skija-demo-1.0.2.jar
java -jar target/image-skija-demo-1.0.2.jar --out out.png
```

也可以指定模板 JSON：
```bash
java -jar target/image-skija-demo-1.0.2.jar --template src/main/resources/template.json --out out.png
```

## 3) 模板说明（template.json）
- canvas：画布宽高
- background：底图资源路径（classpath，示例：`assets/bg.png`）
- images：贴图层（支持 cover/contain 两种缩放策略）
- texts：文字层（支持轻量标记：`<b>...</b>`, `<color=#RRGGBB>...</color>`, `<size=NN>...</size>`, `<br/>`）

## 4) 模板可视化编辑器（Web）
打开 `tools/template-editor/index.html`，即可在浏览器中拖拽编辑并导出 `template.json`。

功能：
- 画布/背景设置
- 图片与文字图层的拖拽、缩放、属性编辑
- 导入/导出 JSON（本地文件）

说明：
- 如果 src/背景填写的是 classpath 形式（如 `assets/bg.png`），编辑器会自动按 `src/main/resources/` 去预览，不影响导出的 JSON。

## 5) 业务流程图
见 `docs/flowchart.md`（Mermaid）。

## 6) 平台依赖
当前 pom 默认是 Windows x64：
- `io.github.humbleui:skija-windows-x64`

如果你在 Linux/macOS 上跑，把 pom 里 artifactId 改成对应平台：
- Linux x64：`skija-linux-x64`
- Linux arm64：`skija-linux-arm64`
- macOS x64：`skija-macos-x64`
- macOS arm64：`skija-macos-arm64`

Skija 属于 HumbleUI 的维护分支（JetBrains/Skija 已停止更新）。
