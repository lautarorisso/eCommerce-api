package com.lautarorisso.eCommerce_api.demo;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.List;

/**
 * Sandbox catalog: 30 products in Spanish, priced in ARS (pesos argentinos).
 * Variants (size, colour, switch type) are modelled as separate sellable products.
 * Prices are placeholders for the demo, not current market prices.
 * Images are illustrations served from the frontend's public folder.
 */
public final class DemoCatalog {

  public record Item(String category, String name, String description, BigDecimal price, int stock, String image) {
    Item(String category, String name, String description, String price, int stock, String image) {
      this(category, name, description, new BigDecimal(price), stock, image);
    }
  }

  public static final List<Item> ITEMS = List.of(
      new Item("Electrónica", "Auriculares inalámbricos - Negro", "Auriculares Bluetooth de diadema con cancelación de ruido activa y 30 horas de batería.", "89990.00", 40, "/img/products/auriculares-inalambricos-negro.svg"),
      new Item("Electrónica", "Auriculares inalámbricos - Blanco", "Auriculares Bluetooth de diadema con cancelación de ruido activa y 30 horas de batería.", "89990.00", 35, "/img/products/auriculares-inalambricos-blanco.svg"),
      new Item("Electrónica", "Parlante Bluetooth", "Parlante portátil resistente al agua, con graves potentes y 12 horas de reproducción.", "45990.00", 50, "/img/products/parlante-bluetooth.svg"),
      new Item("Electrónica", "Teclado mecánico 75% - switches Brown", "Teclado compacto con switches táctiles brown y retroiluminación blanca.", "124500.00", 30, "/img/products/teclado-mecanico-75-switches-brown.svg"),
      new Item("Electrónica", "Teclado mecánico 75% - switches Red", "Teclado compacto con switches lineales red y retroiluminación blanca.", "124500.00", 30, "/img/products/teclado-mecanico-75-switches-red.svg"),
      new Item("Electrónica", "Hub USB-C 7 en 1", "Hub de aluminio con HDMI 4K, 2 puertos USB-A, lector de SD y microSD y carga de 100 W.", "38900.00", 60, "/img/products/hub-usb-c-7-en-1.svg"),
      new Item("Electrónica", "Webcam Full HD 1080p", "Webcam con enfoque automático, doble micrófono y tapa de privacidad.", "42500.00", 45, "/img/products/webcam-full-hd-1080p.svg"),
      new Item("Ropa", "Remera básica - Negro / M", "Remera de algodón 100%, cuello redondo y corte regular.", "18900.00", 60, "/img/products/remera-basica-negro-m.svg"),
      new Item("Ropa", "Remera básica - Negro / L", "Remera de algodón 100%, cuello redondo y corte regular.", "18900.00", 60, "/img/products/remera-basica-negro-l.svg"),
      new Item("Ropa", "Remera básica - Blanco / M", "Remera de algodón 100%, cuello redondo y corte regular.", "18900.00", 60, "/img/products/remera-basica-blanco-m.svg"),
      new Item("Ropa", "Remera básica - Blanco / L", "Remera de algodón 100%, cuello redondo y corte regular.", "18900.00", 60, "/img/products/remera-basica-blanco-l.svg"),
      new Item("Ropa", "Buzo polar - Gris / M", "Buzo con interior polar y bolsillo canguro.", "52900.00", 35, "/img/products/buzo-polar-gris-m.svg"),
      new Item("Ropa", "Buzo polar - Gris / L", "Buzo con interior polar y bolsillo canguro.", "52900.00", 35, "/img/products/buzo-polar-gris-l.svg"),
      new Item("Ropa", "Buzo polar - Azul marino / L", "Buzo con interior polar y bolsillo canguro.", "52900.00", 25, "/img/products/buzo-polar-azul-marino-l.svg"),
      new Item("Libros", "Manual de arquitectura limpia", "Guía práctica para estructurar sistemas de software mantenibles.", "34900.00", 25, "/img/products/manual-de-arquitectura-limpia.svg"),
      new Item("Libros", "El backend pragmático", "Patrones prácticos para construir APIs REST y servicios confiables.", "29900.00", 25, "/img/products/el-backend-pragmatico.svg"),
      new Item("Libros", "Cocina para principiantes", "Más de 100 recetas simples, con fotos paso a paso.", "22900.00", 30, "/img/products/cocina-para-principiantes.svg"),
      new Item("Hogar y jardín", "Maceta de cerámica - Blanca", "Maceta minimalista de cerámica esmaltada de 20 cm, con orificio de drenaje y plato.", "14900.00", 50, "/img/products/maceta-de-ceramica-blanca.svg"),
      new Item("Hogar y jardín", "Maceta de cerámica - Terracota", "Maceta minimalista de cerámica esmaltada de 20 cm, con orificio de drenaje y plato.", "14900.00", 50, "/img/products/maceta-de-ceramica-terracota.svg"),
      new Item("Hogar y jardín", "Lámpara LED de escritorio", "Lámpara regulable con 3 temperaturas de color y puerto USB para cargar.", "27900.00", 40, "/img/products/lampara-led-de-escritorio.svg"),
      new Item("Deportes", "Mat de yoga - Azul", "Mat antideslizante de 6 mm con correa para llevarlo.", "24900.00", 45, "/img/products/mat-de-yoga-azul.svg"),
      new Item("Deportes", "Mat de yoga - Verde", "Mat antideslizante de 6 mm con correa para llevarlo.", "24900.00", 45, "/img/products/mat-de-yoga-verde.svg"),
      new Item("Deportes", "Zapatillas running - Talle 42", "Zapatillas livianas y transpirables con suela acolchada.", "74900.00", 20, "/img/products/zapatillas-running-talle-42.svg"),
      new Item("Deportes", "Zapatillas running - Talle 43", "Zapatillas livianas y transpirables con suela acolchada.", "74900.00", 20, "/img/products/zapatillas-running-talle-43.svg"),
      new Item("Comidas y bebidas", "Café de especialidad 1 kg", "Granos de arábica de origen único, tueste medio, con notas de caramelo y cacao.", "21900.00", 70, "/img/products/cafe-de-especialidad-1-kg.svg"),
      new Item("Comidas y bebidas", "Té verde surtido (40 saquitos)", "Té verde premium: clásico, jazmín, menta y limón.", "12500.00", 80, "/img/products/te-verde-surtido-40-saquitos.svg"),
      new Item("Juguetes", "Bloques de madera (100 piezas)", "Bloques de madera de colores en caja reutilizable, desde los 3 años.", "26900.00", 40, "/img/products/bloques-de-madera-100-piezas.svg"),
      new Item("Juguetes", "Juego de estrategia de mesa", "De 2 a 4 jugadores, 45 minutos. Fácil de aprender y difícil de dominar.", "32000.00", 30, "/img/products/juego-de-estrategia-de-mesa.svg"),
      new Item("Salud y belleza", "Crema hidratante facial", "Crema hidratante diaria con ácido hialurónico, 50 ml.", "18900.00", 55, "/img/products/crema-hidratante-facial.svg"),
      new Item("Salud y belleza", "Sérum de vitamina C", "Sérum iluminador con 10% de vitamina C, 30 ml.", "24900.00", 45, "/img/products/serum-de-vitamina-c.svg"));

  /** Category names of the catalog, in the order they are first used. */
  public static List<String> categories() {
    return ITEMS.stream().map(Item::category).distinct().toList();
  }

  /** Stable key derived from a name: lowercase ASCII words joined by hyphens. */
  public static String key(String name) {
    String ascii = Normalizer.normalize(name, Normalizer.Form.NFKD).replaceAll("\\p{M}", "");
    // Runs of other characters become one hyphen; then a hyphen left at either end goes.
    return ascii.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceFirst("^-", "").replaceFirst("-$", "");
  }

  private DemoCatalog() {
  }
}
