# <img src="docs/brand/recora-icon.svg" width="160" height="160" vspace="14" alt="Recora logo"><br>Recora

**找到你保存过的东西。**

[Automology Labs](https://www.automologylabs.com) 的开源项目

[English](README.md) | [Español](README.es.md) | [Français](README.fr.md) | [हिन्दी](README.hi.md) | [日本語](README.ja.md) | [Português (Brasil)](README.pt-BR.md) | 简体中文

[![Latest release](https://img.shields.io/badge/release-v0.8.8-0B7A6C?style=flat-square)](https://github.com/AutomologyLabs/Recora/releases/latest)
[![CI](https://github.com/AutomologyLabs/Recora/actions/workflows/ci.yml/badge.svg?branch=main&style=flat-square)](https://github.com/AutomologyLabs/Recora/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-GPL--3.0-0070BA?style=flat-square)](LICENSE)

## Recora 是什么

Recora 是一个 Android 应用,它把你保存在手机里的东西集中到一个可搜索的资料库。截图和照片会被自动收录,语音笔记、文字笔记、书签和文件通过系统分享进入应用。设备上的 AI 为每个条目生成描述并建立离线搜索索引,保存很久之后也能按内容搜到。

任何数据都不离开手机。没有账号,没有云端后端,没有 API 密钥。网络只用于两件事:你主动要求时下载端侧模型,以及读取收藏网页的标题。见 [ADR-009](docs/architecture/decisions/ADR-009-local-only-ai.md)。

| 领域 | Recora 的做法 |
| --- | --- |
| **收录** | 自动索引截图和照片,其余内容通过分享入口进入。多张图片的导入可以合并,也可以分开保存。 |
| **理解** | 端侧 OCR(ML Kit)、图像标签(ML Kit)、语音转文字(Vosk)和文本增强(LiteRT-LM)共同描述每个条目。 |
| **搜索** | 词法与语义结合的混合搜索,离线可用。结果直接指向原始文件。 |
| **隐私** | 所有处理都在设备上完成。删除的内容进入回收站,保留 30 天。 |
| **界面** | 支持时间轴缩放和双指调节网格密度的图库、导航抽屉、详情查看器、主屏幕小组件,以及点击时的触觉反馈。 |
| **语言** | 英语、西班牙语、法语、印地语、日语、巴西葡萄牙语和简体中文。 |

## 主要特性

- **本地优先。** 每条记忆都留在手机上,搜索不需要网络。
- **端侧 AI。** 增强、OCR、打标和转写全部在本地运行,使用 LiteRT-LM、ML Kit、MediaPipe 和 Vosk。模型不随 APK 发布,下载时校验摘要。
- **混合搜索。** 词法索引和语义索引结合,精确的词和含义都能找到条目。
- **原始文件说了算。** 标签、摘要等派生数据可以重建;源文件永远不会被修改。
- **七种语言。** 所有界面文本在七个语言环境下同步提供。

## 安装

Recora 需要 Android 15 或更新版本。

从[最新发布](https://github.com/AutomologyLabs/Recora/releases/latest)下载 APK 并安装。首次启动时授予照片权限,截图才能被索引,然后在设置中下载端侧模型。

从源码构建 Recora:

```
git clone https://github.com/AutomologyLabs/Recora.git
cd Recora
./gradlew :app:assembleDebug
```

构建需要 JDK 27(推荐 Temurin)和包含 `android-37.2` 平台的 Android SDK。Gradle 通过 wrapper 使用,无需单独安装。不需要配置任何 API 密钥或后端。

## 使用

| 任务 | 位置 |
| --- | --- |
| 保存内容 | 在任何应用中分享给 Recora,或者把截图、照片放进相机文件夹。 |
| 查找内容 | 在图库或主屏幕小组件中搜索。筛选器按类型和日期收窄结果。 |
| 调整条目的描述方式 | 设置中有增强提示词和模型控制。 |
| 删除内容 | 删除会把条目移入回收站,在那里保留 30 天。 |

## 文档

- [架构](docs/architecture/architecture.md):模块边界和依赖规则
- [数据模型](docs/architecture/data-model.md):Room 表结构,以及内容与派生数据的关系
- [端侧 AI](docs/architecture/on-device-ai.md):本地模型栈和模型的分发方式
- [决策记录](docs/architecture/decisions/):九份 ADR,涉及产品边界、检索设计、数据归属和仅本地 AI 政策
- [基准测试方法](docs/benchmark/methodology.md):检索质量如何度量
- [实现状态](docs/development/IMPLEMENTATION_STATE.md):已发布的内容和进行中的工作

## 参与贡献

欢迎提交 bug 报告和 pull request。[CONTRIBUTING.md](CONTRIBUTING.md) 说明了工具链、测试命令和改动需要遵守的规则,包括七种语言环境下字符串的同步要求。

## 许可证

Recora 以 [GNU GPL v3](LICENSE) 授权。本项目包含衍生自第三方 MIT 许可源代码的 Android 实现。署名信息与依赖库的许可证见 [NOTICE](NOTICE)。

Copyright © 2026 [Automology Labs](https://www.automologylabs.com). 第三方代码和库保留各自的许可证。
