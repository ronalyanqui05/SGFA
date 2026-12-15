package pe.edu.sigfa.ocr.service;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ExtractorDatosEstudianteTest {

    @Test
    void extraeDatosCuandoElTextoTraeEtiquetasClaras() {
        String texto = """
                INSTITUTO DE EDUCACION SUPERIOR
                DNI: 45678912
                APELLIDO PATERNO: QUISPE
                APELLIDO MATERNO: MAMANI
                NOMBRES: JUAN CARLOS
                FECHA DE NACIMIENTO: 15/03/2001
                """;

        var datos = ExtractorDatosEstudiante.extraer(texto);

        assertThat(datos.dni()).isEqualTo("45678912");
        assertThat(datos.apellidoPaterno()).isEqualTo("QUISPE");
        assertThat(datos.apellidoMaterno()).isEqualTo("MAMANI");
        assertThat(datos.nombres()).isEqualTo("JUAN CARLOS");
        assertThat(datos.fechaNacimiento()).isEqualTo(LocalDate.of(2001, 3, 15));
    }

    @Test
    void partePellidosJuntosComoMejorEsfuerzoCuandoNoHayPaternoMaternoSeparados() {
        String texto = "Apellidos: PEREZ GOMEZ\nNombres: ANA";

        var datos = ExtractorDatosEstudiante.extraer(texto);

        assertThat(datos.apellidoPaterno()).isEqualTo("PEREZ");
        assertThat(datos.apellidoMaterno()).isEqualTo("GOMEZ");
    }

    @Test
    void noFallaYDevuelveCamposNulosConTextoVacioOIrrelevante() {
        var datos = ExtractorDatosEstudiante.extraer("texto sin ningun dato reconocible");

        assertThat(datos.dni()).isNull();
        assertThat(datos.nombres()).isNull();
        assertThat(datos.apellidoPaterno()).isNull();
        assertThat(datos.fechaNacimiento()).isNull();

        var datosVacio = ExtractorDatosEstudiante.extraer("");
        assertThat(datosVacio.dni()).isNull();

        var datosNulo = ExtractorDatosEstudiante.extraer(null);
        assertThat(datosNulo.dni()).isNull();
    }
}
