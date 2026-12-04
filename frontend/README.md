# KIMENTS POS — Frontend

Frontend con Next.js App Router, React y TypeScript. Incluye ventas POS, cotizaciones, historial, comprobantes, reportes, catálogo, inventario y administración según los permisos del usuario. Diseño adaptable a móvil y temas claro/oscuro.

## Ejecutar

Requiere Node.js 24 y los servicios Auth, Catálogo/Inventario, Ventas/Clientes y Facturación disponibles.

```sh
cd frontend
npm ci
```

Copiar `.env.example` como `.env.local` y ajustar las URLs privadas de los cuatro servicios y `APP_ORIGIN` al origen exacto del navegador. No subir `.env.local` ni credenciales. Luego:

```sh
npm run dev
```

Por defecto abre en http://localhost:3000. Para usar otro puerto, ejecutar `npm run dev -- --port 3010` y ajustar también `APP_ORIGIN`.

## Verificación y producción

```sh
npm test
npm run typecheck
npm run build
npm start
```

Las URLs de servicios son variables exclusivas del servidor; no usar `NEXT_PUBLIC_`. En producción configurar HTTPS y las direcciones internas correctas. Las credenciales SUNAT, certificados, claves JWT y conexión PostgreSQL corresponden a los servicios backend y no se incluyen en este frontend.

Los datos de empresa, sucursales, usuarios, métodos de pago y series se administran con los servicios correspondientes. Publicar el frontend no crea ni copia una base de datos. Esta versión requiere también las actualizaciones correspondientes de los microservicios; no es suficiente desplegar únicamente el frontend sobre versiones antiguas.

El modo demo local requiere habilitar explícitamente `KIMENTS_LOCAL_DEMO=1` en desarrollo; no activarlo para usar datos reales. Los informes de etapas anteriores permanecen como documentación histórica y no describen todo el alcance actual.

Montserrat se sirve localmente; licencia en `public/fonts/Montserrat-OFL.txt`.
