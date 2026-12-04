-- ============================================================
-- V8: Permisos granulares de Empresa y Facturación Electrónica (MS-04)
-- ============================================================
-- Mantiene intactos los roles y permisos previos de V2 y V4.
-- Operación estrictamente idempotente sin sobrescribir asignaciones externas.
-- ============================================================

INSERT INTO auth.permissions (code, description)
SELECT 'COMPANY_READ', 'Consultar datos fiscales de empresa'
WHERE NOT EXISTS (SELECT 1 FROM auth.permissions WHERE code = 'COMPANY_READ');

INSERT INTO auth.permissions (code, description)
SELECT 'COMPANY_MANAGE', 'Gestionar empresa emisora y establecimientos fiscales'
WHERE NOT EXISTS (SELECT 1 FROM auth.permissions WHERE code = 'COMPANY_MANAGE');

INSERT INTO auth.permissions (code, description)
SELECT 'SUNAT_CONFIG_READ', 'Consultar configuración SUNAT y metadatos de certificado'
WHERE NOT EXISTS (SELECT 1 FROM auth.permissions WHERE code = 'SUNAT_CONFIG_READ');

INSERT INTO auth.permissions (code, description)
SELECT 'SUNAT_CONFIG_MANAGE', 'Configurar credenciales SOL, certificado y parámetros SUNAT'
WHERE NOT EXISTS (SELECT 1 FROM auth.permissions WHERE code = 'SUNAT_CONFIG_MANAGE');

INSERT INTO auth.permissions (code, description)
SELECT 'SUNAT_PRODUCTION_ENABLE', 'Autorizar activación explícita del ambiente SUNAT PRODUCCION'
WHERE NOT EXISTS (SELECT 1 FROM auth.permissions WHERE code = 'SUNAT_PRODUCTION_ENABLE');

INSERT INTO auth.permissions (code, description)
SELECT 'FISCAL_SERIES_READ', 'Consultar series fiscales'
WHERE NOT EXISTS (SELECT 1 FROM auth.permissions WHERE code = 'FISCAL_SERIES_READ');

INSERT INTO auth.permissions (code, description)
SELECT 'FISCAL_SERIES_MANAGE', 'Crear, modificar y activar/desactivar series fiscales'
WHERE NOT EXISTS (SELECT 1 FROM auth.permissions WHERE code = 'FISCAL_SERIES_MANAGE');

INSERT INTO auth.permissions (code, description)
SELECT 'INVOICE_READ', 'Consultar comprobantes fiscales'
WHERE NOT EXISTS (SELECT 1 FROM auth.permissions WHERE code = 'INVOICE_READ');

INSERT INTO auth.permissions (code, description)
SELECT 'INVOICE_CREATE', 'Emitir comprobantes fiscales'
WHERE NOT EXISTS (SELECT 1 FROM auth.permissions WHERE code = 'INVOICE_CREATE');

INSERT INTO auth.permissions (code, description)
SELECT 'INVOICE_VOID', 'Emitir comunicaciones de baja de comprobantes'
WHERE NOT EXISTS (SELECT 1 FROM auth.permissions WHERE code = 'INVOICE_VOID');

INSERT INTO auth.permissions (code, description)
SELECT 'FISCAL_SUMMARY_MANAGE', 'Generar y gestionar resúmenes diarios de boletas'
WHERE NOT EXISTS (SELECT 1 FROM auth.permissions WHERE code = 'FISCAL_SUMMARY_MANAGE');

-- Asignar todos los permisos administrativos y fiscales de esta etapa únicamente al rol ADMIN.
-- Los roles VENTAS y VENTAS_ALMACEN conservan INVOICE_READ e INVOICE_CREATE de V2,
-- y ALMACEN conserva exclusivamente sus permisos de inventario sin capacidades fiscales.
INSERT INTO auth.role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM auth.roles r
CROSS JOIN auth.permissions p
WHERE r.code = 'ADMIN'
  AND p.code IN (
    'COMPANY_READ',
    'COMPANY_MANAGE',
    'SUNAT_CONFIG_READ',
    'SUNAT_CONFIG_MANAGE',
    'SUNAT_PRODUCTION_ENABLE',
    'FISCAL_SERIES_READ',
    'FISCAL_SERIES_MANAGE',
    'INVOICE_READ',
    'INVOICE_CREATE',
    'INVOICE_VOID',
    'FISCAL_SUMMARY_MANAGE'
  )
ON CONFLICT DO NOTHING;
