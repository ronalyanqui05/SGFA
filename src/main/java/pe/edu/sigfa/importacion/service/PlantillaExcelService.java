package pe.edu.sigfa.importacion.service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import pe.edu.sigfa.common.exception.SigfaException;

/**
 * Genera las plantillas .xlsx de la Fase 13 -- cabecera en negrita mas
 * una fila de ejemplo, para que quien llena el Excel vea de entrada el
 * orden de columnas y un valor valido de referencia (p.ej. que "Sexo"
 * espera M/F, no "Masculino").
 */
@Service
public class PlantillaExcelService {

    public void escribirPlantillaEstudiantes(Path destino) {
        String[] cabecera = {"Codigo", "DNI", "Apellido Paterno", "Apellido Materno", "Nombres", "Sexo (M/F)",
                "Fecha Nacimiento (AAAA-MM-DD)", "Direccion", "Telefono", "Correo",
                "Programa (codigo EXACTO de Catalogos academicos, opcional)",
                "Plan (codigo EXACTO del plan dentro de ese Programa, opcional, obligatorio si Programa tiene dato)",
                "Fecha Inicio Trayectoria (AAAA-MM-DD, opcional, solo si Programa/Plan tienen dato)"};
        String[] ejemplo = {"2026001", "70123456", "Quispe", "Mamani", "Ana Maria", "F", "2001-05-14",
                "Jr. Los Andes 123", "951234567", "ana.quispe@correo.com", "EI", "EI-2024", "2024-03-01"};
        escribir(destino, "Estudiantes", cabecera, ejemplo);
    }

    public void escribirPlantillaNotas(Path destino) {
        String[] cabecera = {"Codigo Estudiante", "DNI", "Apellido Paterno", "Apellido Materno", "Nombres",
                "Programa (codigo EXACTO de Catalogos academicos, dejar vacio si el estudiante ya tiene trayectoria)",
                "Plan (codigo EXACTO del plan dentro de ese Programa, dejar vacio si el estudiante ya tiene trayectoria)",
                "Fecha Inicio Trayectoria (AAAA-MM-DD, opcional, solo si Programa/Plan tienen dato)",
                "Ciclo (numero)", "Curso (codigo)", "Periodo (nombre)", "Nota", "Situacion (codigo)", "Observacion"};
        String[] ejemplo = {"2026001", "70123456", "Quispe", "Mamani", "Ana Maria", "EI", "EI-2024", "2024-03-01",
                "1", "MAT101", "2026-I", "16", "APROBADO", ""};
        escribir(destino, "Notas", cabecera, ejemplo);
    }

    private void escribir(Path destino, String nombreHoja, String[] cabecera, String[] ejemplo) {
        try (XSSFWorkbook libro = new XSSFWorkbook()) {
            Sheet hoja = libro.createSheet(nombreHoja);

            CellStyle estiloCabecera = libro.createCellStyle();
            Font fuenteNegrita = libro.createFont();
            fuenteNegrita.setBold(true);
            estiloCabecera.setFont(fuenteNegrita);

            Row filaCabecera = hoja.createRow(0);
            for (int i = 0; i < cabecera.length; i++) {
                Cell celda = filaCabecera.createCell(i);
                celda.setCellValue(cabecera[i]);
                celda.setCellStyle(estiloCabecera);
            }

            Row filaEjemplo = hoja.createRow(1);
            for (int i = 0; i < ejemplo.length; i++) {
                filaEjemplo.createCell(i).setCellValue(ejemplo[i]);
            }

            for (int i = 0; i < cabecera.length; i++) {
                hoja.autoSizeColumn(i);
            }

            try (OutputStream salida = Files.newOutputStream(destino)) {
                libro.write(salida);
            }
        } catch (IOException e) {
            throw new SigfaException("No se pudo generar la plantilla Excel.", e);
        }
    }
}
