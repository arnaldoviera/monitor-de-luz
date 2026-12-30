# Cambios respecto de la app original

`app-android/` es una versión modificada de [PowerOutageMonitor](https://github.com/bennymamo/PowerOutageMonitor) 1.1.8, commit `95a0416df39146a4c9c8a34b647e2d15ab83b36c`. Las modificaciones son del 27 y 28 de diciembre de 2026 y se publican con la misma licencia, GPLv3.

- Mails, pantallas principales y notificaciones en español rioplatense.
- Avisos de batería por escalones: 30, 20, 10 y 5 %.
- Contador de cortes de las últimas 24 horas y enlace al tablero en cada mail.
- Envío del historial a un tablero propio en Google Sheets.
- Señal de vida cada 10 minutos a Healthchecks.io.
- La hora de vuelta de la luz es la real, no la de la confirmación.
- Sin copias automáticas de Google, que cerraban la app, y con una alarma que la reinicia si Android la cierra.
- Enlace del tablero que abre aunque el navegador tenga varias cuentas de Google.
- Remitente y asunto de los mails con el nombre que le pongas al monitor.

En desarrollo para la 1.1.8-es9 (30 de diciembre de 2026, todavía sin probar en un celular):

- Vigilancia del internet de la casa por wifi y de los datos del chip, con mail cuando fallan y cuando vuelven. Arranca apagada: Ajustes › Tablero y avisos periódicos › Internet y chip.
- Si el wifi está conectado pero sin internet, el mail, la señal de vida y el tablero hacen un segundo intento por el chip.

Quedan algunos textos en inglés en funciones que este proyecto no usa, como EcoFlow. No se incluyen los documentos ni las herramientas de publicación del proyecto original.
