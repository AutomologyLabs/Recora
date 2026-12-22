# <img src="docs/brand/recora-icon.svg" width="160" height="160" vspace="14" alt="Recora logo"><br>Recora

**Encontre o que você salvou.**

Um projeto de código aberto da [Automology Labs](https://www.automologylabs.com)

[English](README.md) | [Español](README.es.md) | [Français](README.fr.md) | [हिन्दी](README.hi.md) | [日本語](README.ja.md) | Português (Brasil) | [简体中文](README.zh-CN.md)

[![Latest release](https://img.shields.io/badge/release-v0.8.8-0B7A6C?style=flat-square)](https://github.com/AutomologyLabs/Recora/releases/latest)
[![CI](https://github.com/AutomologyLabs/Recora/actions/workflows/ci.yml/badge.svg?branch=main&style=flat-square)](https://github.com/AutomologyLabs/Recora/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-GPL--3.0-0070BA?style=flat-square)](LICENSE)

## O que é o Recora?

O Recora é um aplicativo Android que junta o que você salva no celular em uma biblioteca com busca. Capturas de tela e fotos são indexadas automaticamente, e notas de voz, notas de texto, favoritos e arquivos chegam pelo menu de compartilhar. Uma IA no próprio aparelho descreve cada item e o indexa para busca offline, então você busca pelo que ele diz muito depois de tê-lo salvado.

Nada sai do celular. Não há conta, nem backend na nuvem, nem chave de API. A rede é usada para duas coisas apenas: baixar um modelo no dispositivo quando você pede, e ler o título de uma página salva nos favoritos. Veja o [ADR-009](docs/architecture/decisions/ADR-009-local-only-ai.md).

| Área | Como o Recora faz |
| --- | --- |
| **Captura** | Indexação automática de capturas de tela e fotos, além do menu de compartilhar para todo o resto. Importações com várias imagens podem ser agrupadas ou mantidas separadas. |
| **Entendimento** | OCR no dispositivo (ML Kit), rótulos de imagem (ML Kit), voz para texto (Vosk) e enriquecimento de texto (LiteRT-LM) descrevem cada item. |
| **Busca** | Busca híbrida léxica e semântica que funciona offline. Os resultados levam ao arquivo original. |
| **Privacidade** | Todo o processamento acontece no aparelho. Itens excluídos vão para a lixeira e ficam lá por 30 dias. |
| **Interface** | Galeria com zoom de linha do tempo e densidade de grade por pinça, gaveta de navegação, visualizador de detalhes, widgets na tela inicial e feedback tátil ao tocar. |
| **Idiomas** | Inglês, espanhol, francês, híndi, japonês, português do Brasil e chinês simplificado. |

## Recursos principais

- **Local primeiro.** Cada memória fica no celular, e a busca funciona sem rede.
- **IA no dispositivo.** Enriquecimento, OCR, rotulagem e transcrição rodam localmente com LiteRT-LM, ML Kit, MediaPipe e Vosk. Os modelos são entregues à parte e baixados com digest verificado.
- **Busca híbrida.** Índices léxico e semântico são combinados, então palavras exatas e significado encontram o item.
- **O original manda.** Dados derivados, como rótulos e resumos, podem ser reconstruídos; o arquivo de origem nunca é alterado.
- **Traduzido em sete idiomas.** Todo texto visível é publicado nas sete localizações.

## Instalação

O Recora exige Android 15 ou mais novo.

Baixe o APK da [última versão](https://github.com/AutomologyLabs/Recora/releases/latest) e instale. No primeiro início, conceda a permissão de fotos para que as capturas sejam indexadas e baixe o modelo no dispositivo pelas Configurações.

Para compilar o Recora do código-fonte:

```
git clone https://github.com/AutomologyLabs/Recora.git
cd Recora
./gradlew :app:assembleDebug
```

A compilação precisa de JDK 27 (recomendamos o Temurin) e do Android SDK com a plataforma `android-37.2`. O Gradle vem pelo wrapper, então não é preciso instalar nada. Não há chave de API nem backend para configurar.

## Uso

| Tarefa | Onde |
| --- | --- |
| Salvar algo | Compartilhe com o Recora de qualquer aplicativo, ou deixe uma captura ou foto na pasta da câmera. |
| Encontrar algo | Busque pela galeria ou por um widget. Os filtros restringem por tipo e data. |
| Mudar como os itens são descritos | As Configurações têm o prompt de enriquecimento e os controles do modelo. |
| Remover algo | Excluir move o item para a lixeira, onde ele fica por 30 dias. |

## Documentação

- [Arquitetura](docs/architecture/architecture.md): limites de módulos e regras de dependência
- [Modelo de dados](docs/architecture/data-model.md): o esquema do Room e como o conteúdo se liga aos dados derivados
- [IA no dispositivo](docs/architecture/on-device-ai.md): a pilha de modelos locais e como eles são entregues
- [Registros de decisão](docs/architecture/decisions/): nove ADRs sobre o limite do produto, o desenho da recuperação, a propriedade dos dados e a política de IA local
- [Metodologia de benchmark](docs/benchmark/methodology.md): como a qualidade da recuperação é medida
- [Estado da implementação](docs/development/IMPLEMENTATION_STATE.md): o que já foi lançado e o que está em andamento

## Contribuir

Relatos de bugs e pull requests são bem-vindos. O [CONTRIBUTING.md](CONTRIBUTING.md) cobre as ferramentas, os comandos de teste e as regras que uma mudança precisa seguir, incluindo a paridade de textos nas sete localizações.

## Licença

O Recora é distribuído sob a [GNU GPL v3](LICENSE). O projeto inclui implementação Android derivada de código de terceiros sob licença MIT. Veja o [NOTICE](NOTICE) para atribuição e as licenças das dependências incluídas.

Copyright © 2026 [Automology Labs](https://www.automologylabs.com). O código e as bibliotecas de terceiros mantêm suas próprias licenças.
