# Plan: monitoreo de internet, chip y reinicio del módem

Plan del 29 de diciembre de 2026 para la versión **1.1.8-es9**. Está terminado y revisado; todavía no hay código nuevo. Parte de la 1.1.8-es8, commit `48e2335`.

Dos revisores independientes, uno de Android y uno de pruebas, lo dieron por "listo con ajustes". Los ajustes ya están incluidos acá.

## Próximo paso

Escribir la etapa 1 (internet por wifi, chip y mails) sobre la rama `compilacion-github`, que compila sola con cada cambio.

## Datos que faltan

- [ ] Chip: si es prepago con pack diario. Si lo es, la prueba del chip baja a una por día.
- [ ] Módem: proveedor, modelo, y si módem y router son un solo aparato.
- [ ] Clave de firma (`monitor-luz.jks` y `clave.txt`). Solo hace falta para actualizar la app ya instalada sin perder la configuración.
- [ ] Velocidad: si se acepta que las mediciones queden en una base pública con la IP de la casa.
- [ ] Comprar el relé Shelly 1 Mini Gen4.

## Decisiones tomadas

- Chequeo de internet cada 30 minutos y a los 10 minutos de volver la luz. Si está todo bien, no hay mail: queda en el tablero.
- Si falla, reintenta a los 2 minutos, avisa por mail y vuelve a avisar cuando internet se restablece.
- La app verifica que el chip tenga datos y avisa por wifi si no navega.
- El módem se reinicia con un relé Shelly 1 Mini Gen4 cableado: uno por caída y no más de uno cada 6 horas.
- La medición de velocidad de bajada y subida queda para la última etapa.
- Los enchufes Shelly que se consiguen son importados de EE. UU. y no se usan: no son para 220 V.

## Regla general

La app prueba internet y el chip solo cuando hay luz estable desde hace 10 minutos o más. Eso cubre la vuelta de la luz, los microcortes, un corte repetido y el arranque del celular. Si la luz se corta en medio de una prueba o de un reinicio, el ciclo se suspende y el resultado se descarta.

## Comportamiento: internet por wifi

| Situación | Qué hace la app | Avisa |
|---|---|---|
| Rutina, cada 30 min | Prueba dos destinos distintos por el wifi | No, queda en el tablero |
| 10 min después de volver la luz | La misma prueba | Solo si falla |
| Falla una prueba | Reintenta a los 2 min | No |
| Falla el reintento, sin relé | Nada más | Mail "internet caído" |
| Falla el reintento, con relé | Reinicia el módem una vez; prueba a los 5 min y, si falla, a los 10 | Un mail: "reinicié y volvió" o "reinicié y sigue caído" |
| El relé no responde | No insiste | Mail "no pude reiniciar el módem" |
| El celular no está conectado al wifi | No reinicia | El mail lo aclara |
| Sigue caído | Prueba cada 30 min, sin más reinicios | Mail cuando vuelve, con la duración |

- "Caído" exige que fallen los dos destinos en los dos intentos.
- Una página del proveedor en lugar de la respuesta esperada cuenta como "sin internet".
- Con más de 3 caídas en 24 horas, un solo mail resumen.

## Comportamiento: datos del chip

| Situación | Qué hace la app | Avisa |
|---|---|---|
| Rutina, cada 4 h | Conexión mínima forzada por la red móvil | No, queda en el tablero |
| La compañía redirige a la página de recarga | Reintenta a los 2 min | Mail por wifi: "el chip no tiene datos" |
| Sin señal o sin respuesta | Pide 3 fallos seguidos en 20 a 30 min | Mail por wifi |
| Chip en falla | Prueba cada 30 min | Mail cuando vuelve a navegar |
| Durante un corte de luz | No prueba | No |

- Además de la prueba web, intenta conectarse al servidor de mail. Algunas compañías dejan pasar las pruebas comunes aunque no haya saldo.
- No informa saldo ni megas restantes: Android no lo expone.
- Si el chip y el wifi fallan a la vez, la app no puede avisar. Avisa Healthchecks.io a los 30 minutos.

## Que los avisos salgan

Cuando el wifi está conectado pero sin internet, la app le avisa a Android para que pase a los datos del chip. Como respaldo, si el mail falla, lo reintenta explícitamente por la red móvil. Lo mismo vale para el tablero y la señal de vida.

## Cambios en la app

Módulo nuevo `integrations/internet/`, con la misma forma que `healthcheck/` y `board/`:

| Archivo | Para qué |
|---|---|
| `InternetCheckPolicy.kt` | Reglas puras: cuándo probar, reintentos, reinicio, avisos. Con pruebas automáticas |
| `InternetCheckStore.kt` | Estado del ciclo, ajustes e historial, en almacenamiento protegido por dispositivo |
| `NetworkProbe.kt` | Pide la red wifi o la móvil y prueba por esa red. Siempre libera el pedido |
| `ProbeClassifier.kt` | Interpreta la respuesta: bien, sin internet, portal o recarga |
| `ModemRestarter.kt` | Orden única al relé, por conexión directa atada al wifi |
| `InternetMonitor.kt` | Une todo; se llama desde `MonitoringService.tickRemoteSignals()` |
| `InternetCheckReceiver.kt` | Alarma propia, para cumplir los tiempos de 2, 5 y 10 minutos |

Cambios en archivos existentes:

- `AndroidManifest.xml`: permiso `CHANGE_NETWORK_STATE` y registro del receptor nuevo.
- `MonitoringService.kt`: una línea en `tickRemoteSignals()` y cancelar la alarma al suspender.
- `AlertProvider.kt`, `AlertQueueEngine.kt`, `PendingAlertRetention.kt`: tipos de aviso nuevos.
- `GmailSmtpClient.kt`, `OutageBoardSync.kt`, `HealthcheckPinger.kt`: respaldo por la red móvil.
- `OutageBoardSync.kt`: manda las últimas mediciones; las velocidades nunca van con valores inválidos.
- `RemoteSignalsSettingsScreen.kt`: ajustes nuevos, botón "probar ahora" y pedido del permiso de red local.
- `DiagnosticsCollector.kt`: estado de internet y del chip, último reinicio, próxima prueba.
- `build.gradle.kts`: versión 1.1.8-es9.

Detalles que cuidar:

- Marca de "prueba en curso", para no lanzar dos pruebas a la vez.
- El reinicio se anota como pedido antes de mandar la orden, para que no se repita si Android cierra la app.
- Trabajos separados para wifi, chip y velocidad, cada uno con su tiempo máximo.
- La función arranca apagada y el relé en modo "solo observar": anota "habría reiniciado" sin tocar nada.

## Relé Shelly 1 Mini Gen4

- Orden verificada en la documentación de Shelly: `Switch.Set` con `on=false` y `toggle_after=10`. Es una sola orden y el relé se vuelve a prender solo.
- Configuración: estado inicial "encendido", autoencendido de respaldo a los 20 segundos, entrada desacoplada y sin contraseña.
- IP fija en el router. La app solo acepta direcciones de la red local.
- Si la orden no recibe respuesta, se toma como "probablemente ejecutada" y no se repite.
- Va cableado en la alimentación del módem por alguien que sepa de electricidad.

## Tablero

- Hoja nueva **Internet**: fecha, tipo (medición o reinicio), wifi, señal, internet, chip, bajada, subida.
- La hoja se crea sola si falta, y un error en el bloque de internet nunca frena el registro de cortes de luz.
- Sin duplicados: cada medición tiene un identificador y se reenvían las últimas 100.
- La página muestra los últimos 30 días.
- Se publica como versión nueva de la misma implementación, para no cambiar el enlace del celular.

## Velocidad

- Servidor: M-Lab, público y sin clave. Recomienda no más de 4 pruebas por día, así que la medición va cada 6 horas.
- Los resultados quedan en una base pública con la IP de la casa.
- Siempre atada al wifi, para no gastar datos del chip. Nunca dispara avisos ni reinicios.
- En un celular viejo mide el techo del teléfono más que el de la línea.

## Etapas

1. Internet por wifi, chip y mails. No necesita el relé.
2. Tablero.
3. Reinicio del módem, primero en modo "solo observar".
4. Velocidad.

## Pruebas automáticas

Van sobre las reglas puras, 20 casos en total. Los principales:

- No prueba sin luz estable de 10 minutos; un microcorte reinicia la espera.
- Un fallo solo no avisa; dos fallos avisan una vez.
- Con relé: un reinicio, prueba a los 5 y a los 10 minutos, un solo mail.
- Corte de luz en medio del ciclo: suspende, no reinicia, no avisa.
- Tras un cierre de la app, no repite el reinicio ni el mail.
- Tope de 6 horas entre reinicios, también si cambia la hora.
- Clasificador: respuesta correcta, portal, sin internet, un destino caído y otro bien.
- Chip: la página de recarga avisa tras un reintento; sin señal pide 3 fallos.

## Prueba en la casa

Antes de empezar, acortar los tiempos en los ajustes y pausar Healthchecks.io. Primero en el teléfono de pruebas, después en el que monitorea.

1. Todo normal y "probar ahora": fila en el tablero, ningún mail.
2. Sacar el cable de internet del módem, sin apagarlo: mail "internet caído", que llega por el chip.
3. Reconectar: un mail "volvió", con la duración.
4. Cargar una dirección de relé inexistente y repetir: mail "no pude reiniciar".
5. Desenchufar módem y cargador más de un minuto: solo mails de luz; internet se prueba después de la espera.
6. Desenchufar 10 segundos: microcorte, ningún mail de internet.
7. Sacar el cable de internet y cortar la luz antes del reintento: solo mail de luz.
8. Probar el chip con wifi: "chip bien", sin mail.
9. Apagar los datos móviles: mail por wifi "el chip no tiene datos"; al activarlos, "el chip volvió".
10. Cerrar la app en plena caída: revive sola y no repite el mail.
11. Con el relé: el módem se apaga 10 segundos y vuelve solo; un solo reinicio.
12. Cortar la corriente del relé un minuto: el módem vuelve solo.

Al terminar, restaurar los tiempos y reanudar Healthchecks.io.

## Sin verificar todavía

- Si un Samsung con Android 8.1 pasa solo a los datos del chip cuando el wifi pierde internet. Por eso está el respaldo explícito.
- Cuánto tarda en levantar la red móvil y cómo se comporta HyperOS en un REDMI.
- Qué deja pasar la compañía del chip cuando no hay saldo.
