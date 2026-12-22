# <img src="docs/brand/recora-icon.svg" width="160" height="160" vspace="14" alt="Recora logo"><br>Recora

**Encuentra lo que guardaste.**

Un proyecto de código abierto de [Automology Labs](https://www.automologylabs.com)

[English](README.md) | Español | [Français](README.fr.md) | [हिन्दी](README.hi.md) | [日本語](README.ja.md) | [Português (Brasil)](README.pt-BR.md) | [简体中文](README.zh-CN.md)

[![Latest release](https://img.shields.io/badge/release-v0.8.8-0B7A6C?style=flat-square)](https://github.com/AutomologyLabs/Recora/releases/latest)
[![CI](https://github.com/AutomologyLabs/Recora/actions/workflows/ci.yml/badge.svg?branch=main&style=flat-square)](https://github.com/AutomologyLabs/Recora/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-GPL--3.0-0070BA?style=flat-square)](LICENSE)

## ¿Qué es Recora?

Recora es una aplicación de Android que reúne lo que guardas en tu teléfono en una biblioteca buscable. Las capturas de pantalla y las fotos se indexan automáticamente, y las notas de voz, las notas de texto, los marcadores y los archivos llegan desde el menú de compartir. La IA en el propio dispositivo describe cada elemento y lo indexa para búsqueda sin conexión, así que puedes buscar por lo que dice mucho después de guardarlo.

Nada sale del teléfono. No hay cuenta, ni backend en la nube, ni clave de API. La red se usa solo para dos cosas: descargar un modelo local cuando tú lo pides, y leer el título de una página que guardaste en marcadores. Ver [ADR-009](docs/architecture/decisions/ADR-009-local-only-ai.md).

| Área | Cómo lo hace Recora |
| --- | --- |
| **Captura** | Indexación automática de capturas y fotos, más el menú de compartir para todo lo demás. Las importaciones de varias imágenes se pueden agrupar o mantener separadas. |
| **Comprensión** | OCR en el dispositivo (ML Kit), etiquetas de imagen (ML Kit), voz a texto (Vosk) y enriquecimiento de texto (LiteRT-LM) describen cada elemento. |
| **Búsqueda** | Búsqueda híbrida léxica y semántica que funciona sin conexión. Los resultados apuntan al archivo original. |
| **Privacidad** | Todo el procesamiento ocurre en el dispositivo. Lo eliminado va a una papelera con retención de 30 días. |
| **Interfaz** | Galería con zoom de línea de tiempo y densidad de cuadrícula por pellizco, cajón de navegación, visor de detalle, widgets de pantalla de inicio y respuesta háptica al tocar. |
| **Idiomas** | Inglés, español, francés, hindi, japonés, portugués de Brasil y chino simplificado. |

## Características principales

- **Local primero.** Cada recuerdo permanece en el teléfono, y la búsqueda funciona sin conexión de red.
- **IA en el dispositivo.** El enriquecimiento, el OCR, el etiquetado y la transcripción se ejecutan localmente con LiteRT-LM, ML Kit, MediaPipe y Vosk. Los modelos se entregan aparte y se descargan con resumen verificado.
- **Búsqueda híbrida.** Se combinan índices léxicos y semánticos, así que tanto las palabras exactas como el significado encuentran el elemento.
- **Los originales mandan.** Los datos derivados, como etiquetas y resúmenes, se pueden reconstruir; el archivo original nunca se modifica.
- **Traducido a siete idiomas.** Cada texto visible se publica en las siete localizaciones.

## Instalación

Recora requiere Android 15 o más nuevo.

Descarga el APK de la [última versión](https://github.com/AutomologyLabs/Recora/releases/latest) e instálalo. Al abrir por primera vez, concede el permiso de fotos para que se indexen las capturas y descarga el modelo local desde Ajustes.

Para compilar Recora desde el código fuente:

```
git clone https://github.com/AutomologyLabs/Recora.git
cd Recora
./gradlew :app:assembleDebug
```

La compilación necesita JDK 27 (se recomienda Temurin) y el SDK de Android con la plataforma `android-37.2`. Gradle llega con el wrapper, así que no hace falta instalarlo. No hay clave de API ni backend que configurar.

## Uso

| Tarea | Dónde |
| --- | --- |
| Guardar algo | Compártelo con Recora desde cualquier aplicación, o deja una captura o foto en la carpeta de la cámara. |
| Encontrar algo | Busca desde la galería o desde un widget. Los filtros acotan por tipo y fecha. |
| Cambiar cómo se describen los elementos | Ajustes tiene el prompt de enriquecimiento y los controles del modelo. |
| Quitar algo | Eliminar mueve el elemento a la papelera, donde se conserva 30 días. |

## Documentación

- [Arquitectura](docs/architecture/architecture.md): límites de módulos y reglas de dependencia
- [Modelo de datos](docs/architecture/data-model.md): el esquema de Room y cómo se relaciona el contenido con los datos derivados
- [IA en el dispositivo](docs/architecture/on-device-ai.md): la pila de modelos locales y cómo se entregan
- [Registros de decisiones](docs/architecture/decisions/): nueve ADR sobre el límite del producto, el diseño de recuperación, la propiedad de los datos y la política de IA local
- [Metodología de benchmarks](docs/benchmark/methodology.md): cómo se mide la calidad de la recuperación
- [Estado de implementación](docs/development/IMPLEMENTATION_STATE.md): qué está publicado y qué está en curso

## Contribuir

Los informes de errores y los pull requests son bienvenidos. [CONTRIBUTING.md](CONTRIBUTING.md) cubre las herramientas, los comandos de prueba y las reglas que debe seguir un cambio, incluida la paridad de textos en las siete localizaciones.

## Licencia

Recora se distribuye bajo la [GNU GPL v3](LICENSE). El proyecto incluye implementación de Android derivada de código fuente de terceros con licencia MIT. Ver [NOTICE](NOTICE) para la atribución y las licencias de las dependencias incluidas.

Copyright © 2026 [Automology Labs](https://www.automologylabs.com). El código y las bibliotecas de terceros conservan sus propias licencias.
