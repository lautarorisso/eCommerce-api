package com.lautarorisso.eCommerce_api.demo;

import java.math.BigDecimal;
import java.util.List;

/** Sandbox catalog: 30 products. Variants (size, colour, switch type) are modelled as separate sellable products. */
public final class DemoCatalog {

  public record Item(String category, String name, String description, BigDecimal price, int stock) {
    Item(String category, String name, String description, String price, int stock) {
      this(category, name, description, new BigDecimal(price), stock);
    }
  }

  public static final List<Item> ITEMS = List.of(
      new Item("Electronics", "Wireless Headphones - Black", "Over-ear Bluetooth headphones with active noise cancelling and 30 hours of battery life.", "129.90", 40),
      new Item("Electronics", "Wireless Headphones - White", "Over-ear Bluetooth headphones with active noise cancelling and 30 hours of battery life.", "129.90", 35),
      new Item("Electronics", "Bluetooth Speaker", "Portable waterproof speaker with deep bass and 12 hours of playback.", "59.00", 50),
      new Item("Electronics", "Mechanical Keyboard - Brown Switches", "Compact 75% mechanical keyboard with tactile brown switches and white backlight.", "89.50", 30),
      new Item("Electronics", "Mechanical Keyboard - Red Switches", "Compact 75% mechanical keyboard with smooth linear red switches and white backlight.", "89.50", 30),
      new Item("Electronics", "USB-C Hub 7-in-1", "Aluminium hub with HDMI 4K, 2x USB-A, SD and microSD readers and 100W power delivery.", "39.99", 60),
      new Item("Electronics", "1080p Webcam", "Full HD webcam with autofocus, dual microphones and privacy shutter.", "49.90", 45),
      new Item("Clothing", "Classic Tee - Black / M", "Soft 100% cotton crew neck t-shirt, regular fit.", "19.90", 60),
      new Item("Clothing", "Classic Tee - Black / L", "Soft 100% cotton crew neck t-shirt, regular fit.", "19.90", 60),
      new Item("Clothing", "Classic Tee - White / M", "Soft 100% cotton crew neck t-shirt, regular fit.", "19.90", 60),
      new Item("Clothing", "Classic Tee - White / L", "Soft 100% cotton crew neck t-shirt, regular fit.", "19.90", 60),
      new Item("Clothing", "Fleece Hoodie - Grey / M", "Warm fleece-lined pullover hoodie with kangaroo pocket.", "44.90", 35),
      new Item("Clothing", "Fleece Hoodie - Grey / L", "Warm fleece-lined pullover hoodie with kangaroo pocket.", "44.90", 35),
      new Item("Clothing", "Fleece Hoodie - Navy / L", "Warm fleece-lined pullover hoodie with kangaroo pocket.", "44.90", 25),
      new Item("Books", "Clean Architecture Handbook", "Practical guide to structuring maintainable software systems.", "34.00", 25),
      new Item("Books", "The Pragmatic Backend", "Hands-on patterns for building reliable REST APIs and services.", "29.50", 25),
      new Item("Books", "Cooking for Beginners", "Over 100 simple recipes with step-by-step photos.", "22.00", 30),
      new Item("Home & Garden", "Ceramic Plant Pot - White", "Minimalist 20 cm glazed ceramic pot with drainage hole and saucer.", "14.90", 50),
      new Item("Home & Garden", "Ceramic Plant Pot - Terracotta", "Minimalist 20 cm terracotta pot with drainage hole and saucer.", "14.90", 50),
      new Item("Home & Garden", "LED Desk Lamp", "Dimmable desk lamp with 3 colour temperatures and USB charging port.", "27.90", 40),
      new Item("Sports", "Yoga Mat - Blue", "6 mm non-slip yoga mat with carrying strap.", "24.90", 45),
      new Item("Sports", "Yoga Mat - Green", "6 mm non-slip yoga mat with carrying strap.", "24.90", 45),
      new Item("Sports", "Running Shoes - Size 42", "Lightweight breathable running shoes with cushioned sole.", "74.90", 20),
      new Item("Sports", "Running Shoes - Size 43", "Lightweight breathable running shoes with cushioned sole.", "74.90", 20),
      new Item("Food & Drinks", "Specialty Coffee Beans 1kg", "Medium roast single-origin arabica beans, notes of caramel and cocoa.", "21.90", 70),
      new Item("Food & Drinks", "Green Tea Selection (40 bags)", "Assorted premium green teas: classic, jasmine, mint and lemon.", "12.50", 80),
      new Item("Toys", "Wooden Building Blocks (100 pcs)", "Colourful beechwood blocks in a reusable storage box, ages 3+.", "26.90", 40),
      new Item("Toys", "Strategy Board Game", "Two to four players, 45 minutes, easy to learn and hard to master.", "32.00", 30),
      new Item("Health & Beauty", "Moisturizing Face Cream", "Daily hydrating cream with hyaluronic acid, 50 ml.", "18.90", 55),
      new Item("Health & Beauty", "Vitamin C Serum", "Brightening serum with 10% vitamin C, 30 ml.", "24.90", 45));

  private DemoCatalog() {
  }
}
