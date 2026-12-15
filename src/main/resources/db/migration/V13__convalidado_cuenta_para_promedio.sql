-- Los cursos convalidados por un traslado interno (con la RD de convalidacion) entran al promedio ponderado de la
-- ficha, como cualquier otra nota: decision de la secretaria academica.
UPDATE situaciones_academicas
   SET cuenta_para_promedio = 1,
       updated_at = strftime('%Y-%m-%dT%H:%M:%SZ', 'now')
 WHERE codigo = 'CONVALIDADO';
