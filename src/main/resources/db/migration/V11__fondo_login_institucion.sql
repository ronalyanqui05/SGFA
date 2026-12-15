-- Fondo de la pantalla de inicio de sesion: una imagen que carga la institucion (como el logo, la ruta apunta a una
-- copia dentro de la carpeta de configuracion). NULL = sin imagen: se usa el fondo oscuro por defecto.
ALTER TABLE instituciones ADD COLUMN fondo_login_path TEXT;
