# Instalar desde cero

Hace falta un Android 6 o posterior con la batería sana, un cargador de pared, un chip con saldo para datos y una cuenta de Gmail que mande los avisos.

## 1. Cuenta que manda los mails

1. En la cuenta de Gmail emisora, activá la [verificación en dos pasos](https://myaccount.google.com/signinoptions/two-step-verification).
2. Creá una [contraseña de aplicación](https://myaccount.google.com/apppasswords). Son 16 letras y se cargan solo en el celular.

## 2. Tablero

1. Con la cuenta emisora, creá una planilla de Google y abrí su proyecto de Apps Script.
2. Reemplazá el código por el de [`tablero/monitor-de-luz.gs`](../tablero/monitor-de-luz.gs), que trae todo en un archivo. Arriba podés cambiar `TITULO` por el nombre de tu lugar.
3. Ejecutá `preparar` y aceptá los permisos. Crea las hojas y las dos claves.
4. Implementalo como aplicación web: se ejecuta como vos y accede cualquier persona. La página solo muestra datos a quien tiene la clave.
5. Volvé a cargar la planilla y, en el menú **Monitor de luz › 2. Ver enlaces**, pegá la dirección que termina en `/exec`. Los dos enlaces quedan en la hoja **Enlaces**.

| Enlace | Para qué | Quién lo puede tener |
|---|---|---|
| Para cargar en el teléfono | Escribe y lee | Solo el celular |
| Para ver el tablero | Solo lee | Quien reciba los mails |

El enlace para ver usa `/a/~/macros/s/` porque el común da error en navegadores con varias cuentas de Google. Es una variante que Google no documenta: si algún día deja de andar, sacale `/a/~` y abrilo en una ventana de incógnito.

## 3. Healthchecks.io

1. Creá una cuenta gratuita y un control con período de 10 minutos y tolerancia de 20.
2. Copiá la dirección que empieza con `https://hc-ping.com/`. Es secreta: quien la tenga puede simular que el celular funciona.

## 4. App

1. Pasá [`monitor-de-luz-1.1.8-es8.apk`](../instalador/) al celular e instalala. También se puede por USB: `adb install -r monitor-de-luz-1.1.8-es8.apk`.
2. Seguí los pasos iniciales: nombre, tiempos y prueba del cargador.
3. En los ajustes de **Mails**, cargá la cuenta, la contraseña de aplicación y quién recibe. Tocá **Guardar y probar**.
4. En **Tablero y avisos periódicos**, cargá el enlace del tablero para el teléfono y la dirección de Healthchecks.io.
5. Sacá la app del ahorro de batería. En algunos Samsung se hace agregándola a **Sin supervisión**.
6. Encendé **Monitoreo** en la pantalla de inicio.

## 5. Prueba

Apagá el wifi, para usar los datos del chip como en un corte de verdad. Desenchufá el cargador más de un minuto y volvé a enchufarlo. Tienen que llegar el mail de corte y el de vuelta, y el corte tiene que aparecer en el tablero.

## Para no perder la configuración

Actualizá instalando encima. **No desinstales la app**: se borran la configuración y el historial. Una versión nueva solo se instala encima si está firmada con la misma clave.
