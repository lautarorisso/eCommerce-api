package com.lautarorisso.eCommerce_api.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.lautarorisso.eCommerce_api.exceptions.InsufficientResourcesException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.SQLRestriction;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "products")
@SQLRestriction("deleted_at IS NULL")
public class ProductEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;
  @Column(nullable = false)
  private String name;
  @Column(nullable = false, length = 500)
  private String description;
  @Column(nullable = false, precision = 12, scale = 2)
  private BigDecimal unitPrice;
  /** Available stock: can be sold right now. */
  @Column(nullable = false)
  private Integer stock;
  /** Set aside by pending orders (not paid yet). */
  @Column(nullable = false)
  private Integer reservedStock = 0;
  /** Deducted for good (payment confirmed). */
  @Column(nullable = false)
  private Integer soldStock = 0;
  @Column(name = "image_url", length = 300)
  private String imageUrl;

  /** Set only on the sandbox catalog: the demo reset identifies its rows by this key. */
  @Column(name = "demo_key", length = 120, unique = true)
  private String demoKey;
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "category_id")
  private CategoryEntity category;

  @Column(name = "deleted_at")
  private LocalDateTime deletedAt;

  @Version
  private Long version;

  public void setImageUrl(String imageUrl) {
    this.imageUrl = imageUrl;
  }

  public ProductEntity(String name, String description, BigDecimal unitPrice, Integer stock) {
    if (name == null || name.isBlank()) {
      throw new IllegalArgumentException("Name cannot be empty");
    }
    if (description == null || description.isBlank()) {
      throw new IllegalArgumentException("Description cannot be empty");
    }
    if (unitPrice == null) {
      throw new IllegalArgumentException("Price cannot be null");
    }
    if (unitPrice.compareTo(BigDecimal.ZERO) < 0) {
      throw new IllegalArgumentException("Price cannot be negative");
    }
    if (stock == null || stock < 0) {
      throw new IllegalArgumentException("Stock cannot be negative");
    }
    if (stock > MAX_STOCK) {
      throw new IllegalArgumentException("A product cannot hold more than " + MAX_STOCK + " units");
    }
    this.name = name;
    this.description = description;
    this.unitPrice = unitPrice;
    this.stock = stock;
  }

  public void changeName(String name) {
    if (name == null || name.isBlank()) {
      throw new IllegalArgumentException("Name cannot be empty");
    }
    this.name = name;
  }

  public void changeDescription(String description) {
    if (description == null || description.isBlank()) {
      throw new IllegalArgumentException("Description cannot be empty");
    }
    this.description = description;
  }

  public void changeCategory(CategoryEntity category) {
    this.category = category;
  }

  public void updatePrice(BigDecimal newPrice) {
    if (newPrice == null) {
      throw new IllegalArgumentException("Price cannot be null");
    }
    if (newPrice.compareTo(BigDecimal.ZERO) <= 0) {
      throw new IllegalArgumentException("Price must be positive");
    }
    this.unitPrice = newPrice;
  }

  /** Upper bound for the units of one product, so a restock can never overflow. */
  public static final int MAX_STOCK = 1_000_000;

  public void restock(int quantity) {
    if (quantity <= 0) {
      throw new IllegalArgumentException("Quantity must be positive");
    }
    if ((long) this.stock + this.reservedStock + quantity > MAX_STOCK) {
      throw new IllegalArgumentException("A product cannot hold more than " + MAX_STOCK + " units");
    }
    this.stock += quantity;
  }

  /** sold -> available (refund before shipping). */
  public void returnSold(int quantity) {
    if (quantity <= 0) {
      throw new IllegalArgumentException("Quantity must be positive");
    }
    if (this.soldStock < quantity) {
      throw new IllegalStateException("Sold stock is lower than the quantity to return for product: " + this.name);
    }
    this.soldStock -= quantity;
    this.stock += quantity;
  }

  public void decreaseStock(int quantity) {
    if (quantity <= 0) {
      throw new IllegalArgumentException("Quantity must be positive");
    }
    if (this.stock < quantity) {
      throw new InsufficientResourcesException("Not enough stock for product: " + this.name);
    }
    this.stock -= quantity;
  }

  public void increaseStock(int quantity) {
    if (quantity <= 0) {
      throw new IllegalArgumentException("Quantity must be positive");
    }
    this.stock += quantity;
  }

  /** available -> reserved. */
  public void reserve(int quantity) {
    if (quantity <= 0) {
      throw new IllegalArgumentException("Quantity must be positive");
    }
    if (this.stock < quantity) {
      throw new InsufficientResourcesException("Not enough stock for product: " + this.name);
    }
    this.stock -= quantity;
    this.reservedStock += quantity;
  }

  /** reserved -> available (cancellation, expiration, failed payment). */
  public void releaseReservation(int quantity) {
    if (quantity <= 0) {
      throw new IllegalArgumentException("Quantity must be positive");
    }
    if (this.reservedStock < quantity) {
      throw new IllegalStateException("Reserved stock is lower than the quantity to release for product: " + this.name);
    }
    this.reservedStock -= quantity;
    this.stock += quantity;
  }

  /** reserved -> sold (payment confirmed). */
  public void commitReservation(int quantity) {
    if (quantity <= 0) {
      throw new IllegalArgumentException("Quantity must be positive");
    }
    if (this.reservedStock < quantity) {
      throw new IllegalStateException("Reserved stock is lower than the quantity to commit for product: " + this.name);
    }
    this.reservedStock -= quantity;
    this.soldStock += quantity;
  }

  public void markAsDemo(String demoKey) {
    this.demoKey = demoKey;
  }

  public void softDelete() {
    this.deletedAt = LocalDateTime.now();
  }

  public void restore() {
    this.deletedAt = null;
  }

  public boolean isDeleted() {
    return this.deletedAt != null;
  }
}