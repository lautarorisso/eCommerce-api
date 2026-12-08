package com.lautarorisso.eCommerce_api.demo;

import java.math.BigDecimal;
import java.util.List;

/**
 * Sandbox catalog: 30 products in Spanish, priced in ARS (pesos argentinos).
 * Variants (size, colour, switch type) are modelled as separate sellable products.
 * Prices are placeholders for the demo, not current market prices.
 */
public final class DemoCatalog {

  public record Item(String category, String name, String description, BigDecimal price, int stock) {
    Item(String category, String name, String description, String price, int stock) {
      this(category, name, description, new BigDecimal(price), stock);
    }
  }

  public static final List<Item> ITEMS = List.of(
      new Item("Electrónica", "Auriculares inalámbricos - Negro", "Auriculares Bluetooth de diadema con cancelación de ruido activa y 30 horas de batería.", "89990.00", 40),
      new Item("Electrónica", "Auriculares inalámbricos - Blanco", "Auriculares Bluetooth de diadema con cancelación de ruido activa y 30 horas de batería.", "89990.00", 35),
      new Item("Electrónica", "Parlante Bluetooth", "Parlante portátil resistente al agua, con graves potentes y 12 horas de reproducción.", "45990.00", 50),
      new Item("Electrónica", "Teclado mecánico 75% - switches Brown", "Teclado compacto con switches táctiles brown y retroiluminación blanca.", "124500.00", 30),
      new Item("Electrónica", "Teclado mecánico 75% - switches Red", "Teclado compacto con switches lineales red y retroiluminación blanca.", "124500.00", 30),
      new Item("Electrónica", "Hub USB-C 7 en 1", "Hub de aluminio con HDMI 4K, 2 puertos USB-A, lector de SD y microSD y carga de 100 W.", "38900.00", 60),
      new Item("Electrónica", "Webcam Full HD 1080p", "Webcam con enfoque automático, doble micrófono y tapa de privacidad.", "42500.00", 45),
      new Item("Ropa", "Remera básica - Negro / M", "Remera de algodón 100%, cuello redondo y corte regular.", "18900.00", 60),
      new Item("Ropa", "Remera básica - Negro / L", "Remera de algodón 100%, cuello redondo y corte regular.", "18900.00", 60),
      new Item("Ropa", "Remera básica - Blanco / M", "Remera de algodón 100%, cuello redondo y corte regular.", "18900.00", 60),
      new Item("Ropa", "Remera básica - Blanco / L", "Remera de algodón 100%, cuello redondo y corte regular.", "18900.00", 60),
      new Item("Ropa", "Buzo polar - Gris / M", "Buzo con interior polar y bolsillo canguro.", "52900.00", 35),
      new Item("Ropa", "Buzo polar - Gris / L", "Buzo con interior polar y bolsillo canguro.", "52900.00", 35),
      new Item("Ropa", "Buzo polar - Azul marino / L", "Buzo con interior polar y bolsillo canguro.", "52900.00", 25),
      new Item("Libros", "Manual de arquitectura limpia", "Guía práctica para estructurar sistemas de software mantenibles.", "34900.00", 25),
      new Item("Libros", "El backend pragmático", "Patrones prácticos para construir APIs REST y servicios confiables.", "29900.00", 25),
      new Item("Libros", "Cocina para principiantes", "Más de 100 recetas simples, con fotos paso a paso.", "22900.00", 30),
      new Item("Hogar y jardín", "Maceta de cerámica - Blanca", "Maceta minimalista de cerámica esmaltada de 20 cm, con orificio de drenaje y plato.", "14900.00", 50),
      new Item("Hogar y jardín", "Maceta de cerámica - Terracota", "Maceta minimalista de cerámica esmaltada de 20 cm, con orificio de drenaje y plato.", "14900.00", 50),
      new Item("Hogar y jardín", "Lámpara LED de escritorio", "Lámpara regulable con 3 temperaturas de color y puerto USB para cargar.", "27900.00", 40),
      new Item("Deportes", "Mat de yoga - Azul", "Mat antideslizante de 6 mm con correa para llevarlo.", "24900.00", 45),
      new Item("Deportes", "Mat de yoga - Verde", "Mat antideslizante de 6 mm con correa para llevarlo.", "24900.00", 45),
      new Item("Deportes", "Zapatillas running - Talle 42", "Zapatillas livianas y transpirables con suela acolchada.", "74900.00", 20),
      new Item("Deportes", "Zapatillas running - Talle 43", "Zapatillas livianas y transpirables con suela acolchada.", "74900.00", 20),
      new Item("Comidas y bebidas", "Café de especialidad 1 kg", "Granos de arábica de origen único, tueste medio, con notas de caramelo y cacao.", "21900.00", 70),
      new Item("Comidas y bebidas", "Té verde surtido (40 saquitos)", "Té verde premium: clásico, jazmín, menta y limón.", "12500.00", 80),
      new Item("Juguetes", "Bloques de madera (100 piezas)", "Bloques de madera de colores en caja reutilizable, desde los 3 años.", "26900.00", 40),
      new Item("Juguetes", "Juego de estrategia de mesa", "De 2 a 4 jugadores, 45 minutos. Fácil de aprender y difícil de dominar.", "32000.00", 30),
      new Item("Salud y belleza", "Crema hidratante facial", "Crema hidratante diaria con ácido hialurónico, 50 ml.", "18900.00", 55),
      new Item("Salud y belleza", "Sérum de vitamina C", "Sérum iluminador con 10% de vitamina C, 30 ml.", "24900.00", 45));

  private DemoCatalog() {
  }
}
