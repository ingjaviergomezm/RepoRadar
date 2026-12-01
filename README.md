# Repo Radar

Vas pasando videos en TikTok y alguien muestra un repositorio que te vendría perfecto para un proyecto. Guardas el video, sigues haciendo scroll y, cuando por fin tienes tiempo de probarlo, ya no recuerdas cómo se llamaba.

**Repo Radar** convierte ese hallazgo en una ficha que sí puedes volver a encontrar. Guarda el enlace desde tu Android, identifica los proyectos del video y reúne en una biblioteca lo que quieres probar, aprender o compartir con tus amigos.

## De «lo guardo para luego» a «ya sé qué probar»

1. **Comparte el video con Repo Radar.** También puedes pegar un enlace o guardar directamente un repositorio público de GitHub.
2. **Analiza el contenido.** Cuando el video está disponible, Radar usa el audio y la imagen para identificar repositorios. Si el enlace no expone el clip, puedes adjuntar el archivo.
3. **Quédate con lo que te interesa.** Cada repositorio identificado tiene su ficha. Radar consulta GitHub para preparar un resumen en español y ejemplos de uso cuando la documentación los respalda. La ficha guarda la fuente original y, cuando está disponible, el momento del video.
4. **Encuéntralo y pásalo.** Busca por nombre o uso, combina categorías con marcas amarillas, naranjas o rojas y toca **Compartir** para enviar el nombre, el resumen y el enlace a un amigo.

Puedes abrir tus resúmenes guardados sin volver a consultar Gemini. El **Histórico** conserva las capturas originales y permite recuperar las que hayas movido a la papelera.

## Cómo probarlo

Esta versión usa un teléfono con **Android 13 o posterior** y una computadora con **Windows** conectada por USB para los análisis. Necesitas PowerShell 7, JDK 17, Python 3.10 o posterior, ADB, Android SDK Platform 36, Android Build Tools para Windows y tu propia [clave de Gemini](https://aistudio.google.com/app/apikey).

Clona el repositorio y ejecuta estos comandos desde su carpeta en PowerShell. Cambia la ruta del SDK por la de tu instalación.

```powershell
.\build.ps1 -Sdk 'C:\ruta\al\Android\Sdk'
python -m pip install --target build/extractors -r requirements-video.txt
.\Start-Radar.ps1
adb -d install -r 'build/Repo Radar.apk'
adb -d reverse tcp:8765 tcp:8765
```

Con el teléfono conectado y la depuración USB habilitada, abre **Repo Radar → Configuración**, pega la clave de Gemini y toca **Validar y guardar**. Puedes configurar la clave desde Windows con `.\Start-Radar.ps1 -ConfigurarGemini`. Si desconectas el teléfono, vuelve a establecer el puente ADB. Si reinicias Windows, vuelve a ejecutar el servidor.

Los extractores dependen de la disponibilidad pública del video. Radar puede probar TikTok, Reels y X. Una publicación de X de la que solo se recupera texto se identifica como cobertura parcial.

## Qué se guarda y qué se envía

Las capturas y fichas se guardan en el almacenamiento privado de la app. El servidor escucha en la interfaz local de Windows y envía a Gemini el contenido que eliges analizar. Los adjuntos tienen un límite de 30 MB. La clave se almacena cifrada en Windows para tu usuario. La compilación genera en `build/` tu token de emparejamiento y tu certificado de firma. Consérvalos en privado para actualizar tu instalación con la misma firma.

## Autor y condiciones de uso

Repo Radar es un proyecto de [Javier Gómez (@ingjaviergomezm)](https://github.com/ingjaviergomezm). El código fuente está disponible para usarlo, estudiarlo, modificarlo y compartirlo con fines no comerciales. Toda copia o versión derivada debe conservar el crédito al creador. La venta y demás formas de comercialización están prohibidas. Consulta la [licencia](LICENSE).
