package pe.edu.sigfa.ocr.service;

/**
 * Una palabra reconocida por OCR junto a su posicion en la imagen (en
 * pixeles). Lo usa {@link ReconocedorActa} para reconstruir una tabla
 * (filas por banda de coordenada Y, columnas por orden de X dentro de
 * cada fila) a partir de una grilla escaneada -- envuelve el
 * {@code net.sourceforge.tess4j.Word} de Tess4J para no filtrar ese tipo
 * (ni {@code java.awt.Rectangle}) fuera de este paquete.
 *
 * @param x posicion horizontal del borde izquierdo, en pixeles.
 * @param y posicion vertical del borde superior, en pixeles.
 */
public record PalabraReconocida(String texto, int x, int y, int ancho, int alto) {

    public int centroX() {
        return x + ancho / 2;
    }

    public int centroY() {
        return y + alto / 2;
    }
}
