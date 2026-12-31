# LockedinIG

App para Android que abre instagram.com con los mensajes y deja bloquear lo que distrae.

Proyecto independiente. No tiene relación con Instagram, Meta ni Konvo.

## Privacidad

- La app no tiene servidor propio: no recopila, envía ni vende datos.
- Inicias sesión en la página de Instagram. La app no lee ni guarda tu contraseña.
- La sesión (cookies), tu nombre de usuario y lo que elijas bloquear se quedan en tu teléfono.
- Solo pide el permiso de Internet.
- Instagram trata tus datos según su propia política de privacidad.
- Para borrar todo: cierra sesión en Instagram y desinstala la app.

## Condiciones

Se ofrece gratis y sin garantías. Instagram puede cambiar su web y hacer que algo deje de funcionar, y sus condiciones de uso se siguen aplicando a tu cuenta.

## Compilar

Necesitas un JDK 11 o superior y el SDK de Android (platform 30 o superior y build-tools).

Crea una vez tu llave de firma (te pedirá una contraseña). Guárdala fuera del repositorio y haz una copia: sin ella no podrás publicar actualizaciones.

```powershell
keytool -genkeypair -keystore <ruta.jks> -alias solo -keyalg RSA -keysize 2048 -validity 10000 -dname CN=SoloMensajes
```

Compila:

```powershell
powershell -ExecutionPolicy Bypass -File app\build.ps1 -AndroidHome <sdk> -JavaHome <jdk> -Keystore <ruta.jks>
```
