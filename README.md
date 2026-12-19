# Control TV

Control remoto por **Wi‑Fi o Bluetooth** para una Android TV (Raspberry Pi 4 con LineageOS 24, Google TV). App
Android para móvil, solo con los botones esenciales. No instala nada en la tele ni usa adb ni root. Arriba de la
pantalla se elige el enlace (Wi‑Fi / Bluetooth); la elección se recuerda.

- **Wi‑Fi:** habla el protocolo **Android TV Remote v2** (el de la app Google TV): emparejamiento en el puerto 6467 y
  control en el 6466, ambos sobre TLS con un certificado de cliente.
- **Bluetooth:** el móvil se presenta a la tele como un **teclado + mando HID** (`BluetoothHidDevice`, Android 9 o
  superior). No usa el protocolo anterior (que solo existe sobre red): la tele trata las pulsaciones como las de
  cualquier mando Bluetooth.

## Botones (v1)

Arriba, Abajo, Izquierda, Derecha, OK, Atrás, Inicio, Volumen +/−, Silencio, Reproducir/Pausa y salto atrás/adelante. Mantener pulsada una
dirección o el volumen repite la pulsación. No hay botón de encendido: esta Pi no tiene modo de espera real.

Con Bluetooth, OK se envía como *Enter*; Atrás, Inicio, volumen, reproducir/pausa y salto atrás/adelante, como teclas de «control de consumo»
(`AC Back`, `AC Home`, …). Los mapas están en `HidReports.kt` (con pruebas).

Se dibujan como un mando convencional: cruceta redonda con OK en el centro, balancín de volumen y una fila multimedia
con iconos. La tecla de cada hueco está en una sola constante, `REMOTE_BUTTONS`, en
`app/src/main/kotlin/.../RemoteButtons.kt`.

## Fecha y hora de la tele

El mando no puede cambiar el reloj de la tele (ni el protocolo Wi‑Fi ni el HID de Bluetooth tienen un comando para eso).
El botón *Fecha y hora* abre una pantalla con la fecha, hora y zona horaria **de este móvil** (en vivo), un mini‑mando
para moverte por los ajustes de la tele y, solo por Wi‑Fi, dos botones que le piden a la tele abrir *Fecha y hora* o
*Ajustes* (`TvLinks` en `RemoteLink.kt`). La tele no confirma esa orden: si no abre nada, la pantalla trae los pasos
manuales. Sin probar con la tele real; si no abre, ajustar los `intent:` de `TvLinks`.

## Compilar

Requiere JDK 17+ y el SDK de Android (API 36; `sdk.dir` en `local.properties`).

```bash
./gradlew :protocol:test          # pruebas del protocolo
./gradlew :app:assembleRelease    # app/build/outputs/apk/release/app-release.apk (firmado con la clave debug)
```

## Cómo está hecho

- `protocol/`: Kotlin puro (JVM). Mensajes protobuf, emparejamiento, sesión de control, certificado de cliente,
  repetición de teclas y los informes HID del enlace Bluetooth. Con pruebas, incluida una tele simulada sobre sockets TLS reales.
- `app/`: Android (Jetpack Compose). Descubrimiento NSD, almacenamiento seguro, estados y pantallas. Los dos enlaces
  (`RemoteController` para Wi‑Fi, `bt/BluetoothController` para Bluetooth) implementan la misma interfaz
  (`RemoteLink`) y dicen la verdad con el mismo `UiState`; solo está activo el que se eligió.

### Bluetooth: cómo funciona y límites

- El emparejamiento Bluetooth lo hace Android (ajustes de Bluetooth del móvil / «Añadir accesorio» de la tele); la app
  muestra los dispositivos ya emparejados y se conecta al que elijas. **Conectado** significa que Android informa de que
  el enlace HID con esa tele está establecido; nunca se muestra conectado sin eso.
- Se reconecta sola si la tele se apaga y vuelve, y solo vive mientras la app está en pantalla (al salir devuelve el
  papel HID al sistema).
- Necesita Android 9+ y que ningún otro programa del móvil esté usando el papel «dispositivo HID». En Android 8 la opción
  Bluetooth no funciona y la pantalla lo explica.
- No hay confirmación a nivel de aplicación: Bluetooth entrega la pulsación o no; no hay un «ping» como en Wi‑Fi.
- Mantener pulsado repite igual que en Wi‑Fi (la app envía pulsar y soltar de forma repetida).

No se usa ninguna librería externa del protocolo: la referencia, [tronikos/androidtvremote2](https://github.com/tronikos/androidtvremote2)
(Apache‑2.0), es de Python, y no se encontró un porte a Kotlin/Java mantenido. Se implementa el protocolo con los
`.proto` reconstruidos de sus descriptores (mismos nombres y números de campo) y se siguen sus flujos.

### Seguridad

- La clave privada del móvil solo se guarda **cifrada** (AES‑GCM con una clave del Android Keystore que no sale de
  él). Ni la clave ni el certificado van al repositorio ni a los logs.
- El certificado de la tele que se ve al emparejar se fija: después solo se acepta ese. Si cambia, la app pide
  emparejar de nuevo.
- Permisos: `INTERNET` y `ACCESS_NETWORK_STATE` (Wi‑Fi) y, para Bluetooth, `BLUETOOTH_CONNECT` («Dispositivos
  cercanos»; `BLUETOOTH` en Android ≤ 11). Sin búsqueda de dispositivos, sin ubicación, sin analítica ni anuncios. La
  conexión solo existe mientras la app está en pantalla (sin servicio en segundo plano). Las claves de emparejamiento
  Bluetooth las guarda Android, no la app.

### Si cambia la IP de la tele

La IP es dinámica (DHCP). Si la tele anuncia su servicio por mDNS, la app la vuelve a encontrar por su nombre. Si se
emparejó solo por IP manual y la tele no anuncia mDNS, no puede: hay que dejar una reserva DHCP para la Pi en el router
o volver a escribir la IP.

## Prueba contra la tele real (Raspberry Pi)

0. **¿Anuncia mDNS?** En el móvil, abre la app sin emparejar: debe aparecer la tele en «Teles encontradas». Desde un PC
   en la misma red también sirve `avahi-browse -rt _androidtvremote2._tcp` (Linux) o `dns-sd -B _androidtvremote2._tcp`
   (macOS). Si no aparece, el camino principal es la IP manual (y conviene reservar la IP en el router).
1. **Emparejar.** Elige la tele de la lista (o escribe su IP, p. ej. `192.168.8.110`), pulsa *Emparejar* y escribe el
   código que aparece en la pantalla de la tele. El estado debe pasar a **Conectado a …**.
2. **Botones.** Prueba cada botón de la tabla de arriba. Mantén pulsadas ▲ ▼ ◀ ▶ y Vol +/−: deben repetirse mientras
   los mantienes y parar al soltar.
3. **Reinicio de la app.** Ciérrala del todo y ábrela: debe pasar a *Conectando…* y luego *Conectado* **sin** pedir
   emparejar otra vez.
4. **Fecha y hora.** Toca *Fecha y hora*: debe verse la hora del móvil avanzando. Pulsa *Abrir «Fecha y hora» en la
   tele*: anota si se abre esa pantalla, solo los ajustes, o nada (por Bluetooth el botón explica que no se puede).
5. **Wi‑Fi.** Apaga y enciende el Wi‑Fi del móvil (y, si puedes, reinicia la tele): el estado debe pasar a
   *Desconectado · reintentando* y volver solo a *Conectado*. Mientras esté desconectado los botones se ven apagados.

### Bluetooth

6. **Emparejar.** En la app elige *Bluetooth*. En la tele: *Ajustes → Mandos y accesorios → Añadir accesorio*. En el
   móvil: *Abrir ajustes de Bluetooth*, toca la tele cuando aparezca y acepta en los dos lados. Vuelve a la app, toca la
   tele en la lista: el estado debe pasar a **Conectado a …**. (Si la tele no aparece o no deja conectar, ese es el
   resultado más importante de esta prueba: anótalo.)
7. **Botones.** Prueba los mismos botones y la repetición al mantener. Atrás e Inicio son los más delicados: comprueba
   que hacen Atrás e Inicio de verdad en la Pi.
8. **Reinicio de la app.** Ciérrala y ábrela: debe reconectar sin volver a emparejar.
9. **Bluetooth.** Apaga y enciende el Bluetooth del móvil y, si puedes, la tele: debe pasar a *Desconectado ·
   reintentando* y volver a *Conectado* sola. Con el Bluetooth apagado debe decirlo y ofrecer activarlo.

Si la tele deja de reconocer al móvil por Wi‑Fi, en la Pi: *Ajustes → Aplicaciones → Ver todas → Mostrar apps del sistema →
Android TV Remote Service → Almacenamiento → Borrar datos*, y empareja de nuevo.

## Licencia

[Apache License 2.0](LICENSE). El protocolo sigue el comportamiento de
[tronikos/androidtvremote2](https://github.com/tronikos/androidtvremote2) (Apache-2.0), cuyos `.proto` se
reconstruyeron para este proyecto.
