# Repo Radar

Vas pasando videos en TikTok y alguien muestra un repositorio que te vendría perfecto para un proyecto. Guardas el video, sigues haciendo scroll y, cuando por fin tienes tiempo de probarlo, ya no recuerdas cómo se llamaba.

**Repo Radar** convierte ese hallazgo en una ficha que sí puedes volver a encontrar. Guarda el enlace desde tu Android, identifica los proyectos del video y reúne en una biblioteca lo que quieres probar, aprender o compartir con tus amigos.

## Descarga y código fuente

- [Descargar Repo Radar para Android (.apk)](https://github.com/ingjaviergomezm/RepoRadar/releases/latest/download/Repo-Radar.apk)
- [Explorar el código fuente de la aplicación Android](android/src/co/radar/ia)
- [Descargar el código fuente de la rama principal en ZIP](https://github.com/ingjaviergomezm/RepoRadar/archive/refs/heads/main.zip)

## Vista previa

![Inicio de Repo Radar con los botones Pegar enlace y Cargar pantallazo, los accesos a Biblioteca, Histórico y Configuración, y el radar en la parte inferior](docs/repo-radar-inicio.png)

## De «lo guardo para luego» a «ya sé qué probar»

1. **Comparte el video con Repo Radar.** También puedes pegar un enlace, guardar directamente un repositorio público de GitHub o tocar **Cargar pantallazo** en Inicio para analizar una imagen por sí sola.
2. **Analiza el contenido.** Cuando el video está disponible, Radar usa el audio y la imagen para identificar repositorios. Si el enlace no expone el clip, puedes adjuntar el archivo.
3. **Quédate con lo que te interesa.** Cada repositorio identificado tiene su ficha. Radar consulta GitHub para preparar un resumen en español y ejemplos de uso cuando la documentación los respalda. La ficha guarda la fuente original y, cuando está disponible, el momento del video.
4. **Encuéntralo y pásalo.** Busca por nombre o uso, combina categorías con marcas amarillas, naranjas o rojas y toca **Compartir** para enviar el nombre, el resumen y el enlace a un amigo.

Puedes abrir tus resúmenes guardados sin volver a consultar Gemini. El **Histórico** conserva las capturas originales y permite recuperar las que hayas movido a la papelera.

## Cómo probarlo

Instala el APK en **Android 13 o posterior**, abre **Configuración**, pega tu [clave de Gemini](https://aistudio.google.com/app/apikey) y toca **Validar y guardar**. El teléfono analiza por Wi‑Fi o datos móviles. ADB es opcional y solo sirve para instalar el APK desde una computadora.

Si actualizas desde la versión que usaba el puente USB, introduce la clave una vez en el teléfono. Tus fichas y capturas se conservan al instalar una actualización con la misma firma.

Radar puede analizar repositorios públicos de GitHub, videos públicos de YouTube y clips de TikTok cuando puede descargar el video de la página pública. Cuando TikTok, Instagram o X no proporcionen un video accesible, puedes adjuntar el archivo. También puedes compartir texto, imágenes o capturas.

### Compilar desde el código fuente

Usa PowerShell 7, JDK 17, Python 3.10 o posterior, Android SDK Platform 36 y Android Build Tools para Windows. Ejecuta desde la carpeta del repositorio y ajusta la ruta del SDK.

```powershell
.\build.ps1 -Sdk 'C:\ruta\al\Android\Sdk'
```

El resultado queda en `build/Repo Radar.apk`. Guarda en privado el certificado de firma generado en `build/` para firmar futuras actualizaciones.

## Qué se guarda y qué se envía

Las capturas y fichas se guardan en el almacenamiento privado de la app. Android Keystore protege la clave en el dispositivo. Repo Radar se conecta por HTTPS con Gemini y GitHub. Envía a Gemini el contenido que eliges analizar y la documentación relevante para los resúmenes. Los adjuntos tienen un límite de 30 MB.

## Autor y condiciones de uso

Repo Radar es un proyecto de [Javier Gómez (@ingjaviergomezm)](https://github.com/ingjaviergomezm). El código fuente está disponible para usarlo, estudiarlo, modificarlo y compartirlo con fines no comerciales. Toda copia o versión derivada debe conservar el crédito al creador. La venta y demás formas de comercialización están prohibidas. Consulta la [licencia](LICENSE).
