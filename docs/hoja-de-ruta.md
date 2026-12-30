# Hoja de ruta

Estado al 30 de diciembre de 2026. Sirve para retomar el trabajo desde otra sesión: qué está hecho, qué falta y en qué orden conviene seguir.

Este repositorio es público. Acá no van nombres, enlaces del tablero, direcciones de Healthchecks.io, contraseñas ni números de serie. Esos datos viven en la memoria local del proyecto (`memoria.md`, fuera del repositorio).

## Dónde está cada cosa

| Qué | Dónde |
|---|---|
| Código de la app | `app-android/` |
| Tablero (Google Sheets + Apps Script) | `tablero/` |
| Instalador firmado | `instalador/monitor-de-luz-1.1.8-es8.apk`, con su suma en `SHA256SUMS.txt` |
| Guías | `docs/instalar.md`, `docs/uso.md`, `docs/desarrollo.md` |
| Lista de cambios sobre la app original | `CAMBIOS.md` |
| Compilación automática | `.github/workflows/compilar.yml`, en la rama `compilacion-github` |
| Plan de la próxima versión (es9) | `docs/plan-internet.md` |

La rama de trabajo es `compilacion-github`. `main` todavía no tiene la compilación automática.

## Hecho

Versión actual: **1.1.8-es8**.

- Mails, pantallas principales y notificaciones en español rioplatense.
- Avisos de batería por escalones: 30, 20, 10 y 5 %.
- Contador de cortes de las últimas 24 horas y enlace al tablero en cada mail.
- Envío del historial a un tablero propio en Google Sheets.
- Señal de vida cada 10 minutos a Healthchecks.io.
- La hora de vuelta de la luz es la real, no la de la confirmación.
- Sin copias automáticas de Google, y con una alarma que reinicia la app si Android la cierra.
- Enlace del tablero que abre aunque el navegador tenga varias cuentas de Google.
- Remitente y asunto de los mails con el nombre que se le ponga al monitor (lo único nuevo de la es8 respecto de la es7).
- Compilación automática en GitHub (29/12): corre las pruebas y arma una versión de desarrollo. Última corrida: aprobada.
- Instalador es8 verificado (30/12): firma original, suma de control correcta.

## Estado de los teléfonos

| Teléfono | Versión | Estado |
|---|---|---|
| Samsung J7 Prime (Android 8.1) | 1.1.8-es7 | Configurado. Monitoreo apagado a mano: no encenderlo sin que el dueño lo pida. |
| Samsung Galaxy S10e (Android 12) | 1.1.8-es8 | Instalación nueva del 30/12. Sin configurar, monitoreo apagado. |
| REDMI Note 15 Pro+ (HyperOS) | Sin la app | Teléfono de pruebas. Tiene activados el modo desarrollador y la depuración USB. |

## Próxima versión: 1.1.8-es9

Monitoreo de internet, del chip y reinicio del módem. El plan completo está en [`plan-internet.md`](plan-internet.md): terminado y revisado el 29/12, **sin código escrito todavía**. Nada de esto está en la es8.

- [ ] **Etapa 1.** Internet por wifi, chip y mails. No necesita el relé. Es el próximo paso.
- [ ] **Etapa 2.** Tablero: hoja nueva **Internet**.
- [ ] **Etapa 3.** Reinicio del módem con un relé, primero en modo "solo observar".
- [ ] **Etapa 4.** Medición de velocidad.

Se escribe sobre la rama `compilacion-github`, que compila sola con cada cambio. Antes de empezar conviene resolver los **Datos que faltan** del plan (chip, módem, clave de firma, velocidad, compra del relé).

## Pendiente de la versión actual

En el orden sugerido.

### 1. Dejar funcionando el S10e

- [ ] Decidir si el S10e reemplaza al J7 o si monitorean los dos. Si son los dos, cada uno con su propio nombre y su propio control de Healthchecks.io.
- [ ] Configurarlo: pasos iniciales, mails, tablero y señal de vida (`docs/instalar.md`, punto 4), o copiarle la configuración del J7.
- [ ] Sacar la app del ahorro de batería (en Samsung, agregarla a **Sin supervisión**).
- [ ] Confirmar que la app funciona bien en Android 12: permisos de notificaciones, alarmas y arranque solo. Hasta ahora solo se probó en Android 8.1.

### 2. Actualizar el J7

- [ ] Instalarle la es8 encima de la es7 con el instalador de `instalador/` (misma firma: conserva la configuración).
- [ ] Mandar un mail de prueba y revisar el enlace del tablero, el remitente y el asunto.
- [ ] Verificar después de actualizar: señal de vida, tablero y **Sin supervisión**.

### 3. Pruebas que faltan

- [ ] Corte real con el teléfono en un cargador de pared. La prueba anterior fue enchufado a una PC, así que la "vuelta" era la de la PC.
- [ ] Repetir la prueba sin wifi, con datos del chip. Hoy el chip no tiene saldo y el mail de corte sale recién cuando vuelve el wifi.
- [ ] Comprobar que un corte llegue a la planilla del tablero.
- [ ] Confirmar que los mails le lleguen al segundo destinatario.

### 4. Repositorio y compilación

- [ ] Revisar los datos de ejemplo de las pruebas de la app y dejar solo valores inventados.
- [ ] Pasar la compilación automática a `main`.
- [ ] Decidir dónde guardar la llave de firma. No está en la PC de trabajo ni en GitHub, así que hoy una versión nueva firmada solo se puede armar donde esté la llave (`docs/desarrollo.md`). La versión que compila GitHub lleva firma de desarrollo y no se instala encima.
- [ ] Traducir los textos que quedan en inglés, si se van a usar esas funciones.

## Para retomar desde otra sesión

1. Leer este archivo, `plan-internet.md` y la memoria local del proyecto.
2. Ver en qué versión está cada teléfono (la app lo muestra en sus ajustes).
3. Seguir por la etapa 1 de la es9, o por el primer punto sin tildar de **Pendiente de la versión actual**.
4. Al terminar, tildar lo hecho y actualizar la fecha de arriba.
