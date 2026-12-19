# Control TV

Control remoto por Wi‑Fi para una Android TV (Raspberry Pi 4 con LineageOS 24, Google TV). App Android para móvil,
solo con los botones esenciales. No instala nada en la tele ni usa adb ni root.

Habla el protocolo **Android TV Remote v2** (el de la app Google TV): emparejamiento en el puerto 6467 y control en el
6466, ambos sobre TLS con un certificado de cliente.

## Botones (v1)

Encender/apagar, Arriba, Abajo, Izquierda, Derecha, OK, Atrás, Inicio, Volumen +/−, Silencio, Reproducir/Pausa y salto atrás/adelante. Mantener pulsada una
dirección o el volumen repite la pulsación. El botón rojo de arriba a la izquierda envía la tecla POWER (la misma que
la app Google TV): la tele decide si se enciende o se apaga. Ojo: una Raspberry Pi no tiene modo de espera real, así que *apagar* puede dejar la
pantalla en reposo y la app en «Desconectado»; *encender* solo funciona si la tele sigue escuchando por Wi‑Fi (ver la lista de pruebas).

Se dibujan como un mando convencional: cruceta redonda con OK en el centro, balancín de volumen y una fila multimedia
con iconos. La tecla de cada hueco está en una sola constante, `REMOTE_BUTTONS`, en
`app/src/main/kotlin/.../RemoteButtons.kt`.

## Escribir en la tele

Dos botones bajo la cruceta abren la escritura con el teclado del móvil:

- **Aa Teclado:** el teclado normal (letras, con el cambio habitual a números y símbolos). Lo que escribes se ve en una
  etiqueta y se envía a la tele a la vez, cambio a cambio (borrar también).
- **123 Números:** solo teclado numérico. Cada cifra se envía como una tecla numérica, así que sirve también para un PIN
  o un canal aunque en la tele no haya un campo de texto.

Hay un botón para borrar un carácter, otro para *Intro* y otro para borrar todo.

- El texto se inserta con el teclado de la propia tele (mensajes `remote_ime_*`), así que admite acentos, ñ y
  cualquier carácter. La tele tiene que anunciar un campo de texto con foco: ve hasta él y pulsa OK. Hasta entonces el
  campo del móvil está desactivado y la pantalla dice por qué.
- Al abrir la pantalla empieza vacía: no lee lo que ya hubiera en el campo de la tele; el botón de borrar un carácter
  actúa también sobre lo que ya estaba escrito allí.

## Compilar

Requiere JDK 17+ y el SDK de Android (API 36; `sdk.dir` en `local.properties`).

```bash
./gradlew :protocol:test          # pruebas del protocolo
./gradlew :app:assembleRelease    # app/build/outputs/apk/release/app-release.apk (firmado con la clave debug)
```

## Cómo está hecho

- `protocol/`: Kotlin puro (JVM). Mensajes protobuf, emparejamiento, sesión de control, certificado de cliente,
  repetición de teclas y escritura de texto. Con pruebas, incluida una tele simulada sobre sockets TLS reales.
- `app/`: Android (Jetpack Compose). Descubrimiento NSD, almacenamiento seguro, estados y pantallas.

No se usa ninguna librería externa del protocolo: la referencia, [tronikos/androidtvremote2](https://github.com/tronikos/androidtvremote2)
(Apache‑2.0), es de Python, y no se encontró un porte a Kotlin/Java mantenido. Se implementa el protocolo con los
`.proto` reconstruidos de sus descriptores (mismos nombres y números de campo) y se siguen sus flujos.

### Seguridad

- La clave privada del móvil solo se guarda **cifrada** (AES‑GCM con una clave del Android Keystore que no sale de
  él). Ni la clave ni el certificado van al repositorio ni a los logs.
- El certificado de la tele que se ve al emparejar se fija: después solo se acepta ese. Si cambia, la app pide
  emparejar de nuevo.
- Permisos: solo `INTERNET` y `ACCESS_NETWORK_STATE`. Sin analítica ni anuncios. La conexión solo existe mientras la
  app está en pantalla (sin servicio en segundo plano).

### Versiones automáticas

Cada vez que se sube código a `main` o a una rama `feature/*`, GitHub Actions (`.github/workflows/build-apk.yml`) pasa los tests,
compila el APK con el siguiente número de versión consecutivo (`0.1.1`, `0.1.2`…, y el código de versión sube igual) y lo publica en
**Releases**: descarga el último `control-tv-0.1.N.apk` desde el móvil y ábrelo; se instala encima de la anterior y conserva el emparejamiento.
Las de ramas `feature/*` salen marcadas como *pre-release*.

Para que cada APK se pueda instalar encima del anterior hace falta firmarlos siempre con la misma clave. Esa clave va en el secreto del repositorio
`ANDROID_KEYSTORE_BASE64` (*Settings → Secrets and variables → Actions*): el contenido en base64 de un `debug.keystore`.
Sin ese secreto el workflow falla a propósito. No hay que meter nunca el keystore en el repositorio.

## Si cambia la IP de la tele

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
4. **Wi‑Fi.** Apaga y enciende el Wi‑Fi del móvil (y, si puedes, reinicia la tele): el estado debe pasar a
   *Desconectado · reintentando* y volver solo a *Conectado*. Mientras esté desconectado los botones se ven apagados.

### Escribir

5. **Teclado.** En la tele, ve hasta un campo de búsqueda y pulsa OK; en la app abre *Aa Teclado*: debe
   activarse el campo y lo que escribas (con acentos y ñ) aparecer en la tele a la vez, también al borrar.
6. **Números.** Abre *123 Números* y teclea un número donde haya un campo o un PIN.

### Encender y apagar

7. **Apagar.** Pulsa el botón rojo con la tele encendida: anota qué pasa (pantalla en reposo, apagado completo o nada).
   La app debería pasar a *Desconectado · reintentando* y no marcar nunca *Conectado* mientras la tele no responda.
8. **Encender.** Con la tele apagada, pulsa de nuevo el botón: si la Pi sigue escuchando por Wi‑Fi, la app vuelve sola a *Conectado* y la tele se enciende;
   si no, habrá que encenderla a mano. Apunta cuál de los dos casos es.

Si la tele deja de reconocer al móvil, en la Pi: *Ajustes → Aplicaciones → Ver todas → Mostrar apps del sistema →
Android TV Remote Service → Almacenamiento → Borrar datos*, y empareja de nuevo.

## Licencia

[Apache License 2.0](LICENSE). El protocolo sigue el comportamiento de
[tronikos/androidtvremote2](https://github.com/tronikos/androidtvremote2) (Apache-2.0), cuyos `.proto` se
reconstruyeron para este proyecto.
