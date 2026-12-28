# ⚡ Monitor de luz

**¿Se cortó la luz en casa y no estás? Que te avise ese celular viejo que tenés en un cajón.**

Lo dejás enchufado con un chip con datos. Cuando el cargador se queda sin corriente, te manda un mail. Cuando la luz vuelve, también.

![Android 6 o posterior](https://img.shields.io/badge/Android-6%20o%20posterior-3ddc84) ![Licencia GPLv3](https://img.shields.io/badge/licencia-GPLv3-blue) ![En español](https://img.shields.io/badge/idioma-espa%C3%B1ol%20rioplatense-74acdf)

<img src="docs/tablero.png" alt="Tablero con el estado actual, el resumen de 24 horas y 7 días y la lista de cortes" width="720">

*Tablero con datos de ejemplo.*

## Así llegan los avisos

> **Casa del lago: se cortó la luz**
> 21:14 h. Batería del monitor: 100%.
> Últimas 24 h: 1 corte, 1 min sin luz.

> **Casa del lago: volvió la luz**
> 22:01 h. El corte duró 47 min.
> Últimas 24 h: 1 corte, 47 min sin luz.

## Qué hace

- 📬 **Avisa por mail** a todas las personas que quieras.
- ⏱️ **No molesta con los parpadeos.** Espera un minuto antes de avisar; los cortes más breves quedan anotados como microcortes.
- 🔋 **Avisa cuánta batería le queda** durante un corte largo: 30, 20, 10 y 5 %.
- 📊 **Guarda todo en un tablero** que abrís desde el celular, con filtro por fechas.
- 💓 **Avisa si deja de responder.** Si pasan 30 minutos sin señales del celular, te llega un mail.
- 🔁 **Vuelve a arrancar solo** si Android lo cierra.

## Cuánto cuesta

Los datos del chip. Gmail, Google Sheets y Healthchecks.io alcanzan con sus planes gratuitos.

## Cómo funciona

```mermaid
flowchart LR
  E[🔌 Enchufe] --> C[📱 Celular viejo]
  C -->|corte, vuelta y batería| M[📬 Mail]
  C -->|historial| T[📊 Tablero en Google Sheets]
  C -->|señal cada 10 min| H[💓 Healthchecks.io]
  H -->|30 min sin señal| M
```

No hay servidores propios. Los datos van a tus cuentas, y la contraseña del mail queda cifrada en el celular.

## Empezar

1. Descargá la app de [`instalador/`](instalador/).
2. Seguí la [guía de instalación](docs/instalar.md).
3. Desenchufá el cargador un minuto y fijate que llegue el mail.

> [!IMPORTANT]
> Durante un corte se apaga el wifi. Revisá que el chip tenga **saldo para datos** y hacé la prueba con el wifi apagado. Sin datos, el aviso recién sale cuando vuelve internet.

## Tené en cuenta

- Usá un celular con la batería sana. Si está hinchada o se calienta, no lo uses.
- Enchufalo directo a la pared. En una PC o un UPS no detecta los cortes de la casa.
- No distingue un corte de un cable desenchufado o un cargador roto.
- La versión 1.1.8-es8 pasó las 316 pruebas automáticas, pero todavía no se probó en un celular. La anterior sí avisó un corte real.
- Es un proyecto casero: no lo uses como única alarma de algo crítico.

## Qué hay en el repositorio

| Carpeta | Contenido |
|---|---|
| [`instalador/`](instalador/) | La app lista para instalar |
| [`app-android/`](app-android/) | Código de la app, en Kotlin |
| [`tablero/`](tablero/) | Código del tablero, en Google Apps Script |
| [`docs/`](docs/) | [Instalar](docs/instalar.md), [usar todos los días](docs/uso.md) y [modificar](docs/desarrollo.md) |

## Créditos y licencia

La app es una versión modificada de [PowerOutageMonitor](https://github.com/bennymamo/PowerOutageMonitor), de bennymamo, que hizo la parte más difícil. Este proyecto no es oficial ni tiene su respaldo. [Acá están los cambios](CAMBIOS.md).

Licencia [GPLv3](LICENSE). Componentes de terceros en [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
