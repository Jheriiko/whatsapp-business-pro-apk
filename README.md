# WhatsApp Business Pro (`com.jheriiko.wabizpro`)

APK Android independiente creada desde cero (Java puro, cero dependencias externas, **sin Termux**) conectada directamente a **Meta WhatsApp Business Cloud API (`v21.0`)**.

## Qué incluye
- **Interfaz oscura auténtica tipo WhatsApp:** lista de chats, avatares, filtros (*Todos*, *No leídos*, *Fijados*, *IA Activa*, *Archivados*), buscador en tiempo real, botón `+` para nuevo chat y separadores de fecha (*Hoy*, *Ayer*).
- **Persistencia local real (`SQLiteOpenHelper`):** guarda chats, mensajes, etiquetas CRM (`Nuevo`, `Cotizado`, `Agendado`, `Cerrado`), fijados, archivados, silenciados y última entrada del cliente.
- **Conexión directa con Meta Cloud API (`MetaCloudClient.java`):** envío de texto, citas (`context.message_id`), reacciones emoji, listado de plantillas `APPROVED` y envío de plantillas.
- **Ventana de 24 horas automática:** contador en la cabecera y banner para abrir el selector de plantillas cuando la ventana expira.
- **Sincronización opcional en la nube (HTTPS):** campo `URL Webhook Sync` (por ejemplo un Cloudflare Worker) para recibir mensajes entrantes y estados reales (`sent`, `delivered`, `read`, `failed`) sin depender de Termux.
- **Seguridad:** `allowBackup="false"`, `usesCleartextTraffic="false"` y credenciales guardadas solo localmente en `SharedPreferences` del teléfono (nunca en el APK ni en GitHub).

## Cómo compilar la APK en GitHub Actions
1. Crea un repositorio nuevo (por ejemplo `whatsapp-business-pro-apk`) y sube el contenido de este ZIP.
2. El workflow `.github/workflows/build.yml` compilará automáticamente con JDK 17 + Gradle 8.7 (`gradle assembleDebug --no-daemon`) y subirá el artefacto **`whatsapp-business-pro-apk`**.
3. Instala la APK, abre **Ajustes (⚙)** y pega tu `Phone Number ID`, `WABA ID` y `Access Token`.
