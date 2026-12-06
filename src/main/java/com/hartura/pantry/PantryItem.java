package com.hartura.pantry;

import java.math.BigDecimal;
import java.time.Instant;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("pantry")
@CompoundIndex(name = "household_normalized_name", def = "{'householdId': 1, 'normalizedName': 1}", unique = true)
public class PantryItem {

    @Id
    private String id;
    private String ownerId;
    private String householdId;
    private String name;
    private String normalizedName;
    private BigDecimal quantity;
    private String unit;
    private String category;
    private int purchaseCount;
    private Instant firstPurchasedAt;
    private Instant lastPurchasedAt;
    private PantryLocation location = PantryLocation.PANTRY;
    private BigDecimal minQuantity = BigDecimal.ZERO;
    private PantryStatus status = PantryStatus.OK;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(String ownerId) {
        this.ownerId = ownerId;
    }

    public String getHouseholdId() {
        return householdId;
    }

    public void setHouseholdId(String householdId) {
        this.householdId = householdId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getNormalizedName() {
        return normalizedName;
    }

    public void setNormalizedName(String normalizedName) {
        this.normalizedName = normalizedName;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public void setQuantity(BigDecimal quantity) {
        this.quantity = quantity;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public int getPurchaseCount() {
        return purchaseCount;
    }

    public void setPurchaseCount(int purchaseCount) {
        this.purchaseCount = purchaseCount;
    }

    public Instant getFirstPurchasedAt() {
        return firstPurchasedAt;
    }

    public void setFirstPurchasedAt(Instant firstPurchasedAt) {
        this.firstPurchasedAt = firstPurchasedAt;
    }

    public Instant getLastPurchasedAt() {
        return lastPurchasedAt;
    }

    public void setLastPurchasedAt(Instant lastPurchasedAt) {
        this.lastPurchasedAt = lastPurchasedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public PantryLocation getLocation() {
        return location;
    }

    public void setLocation(PantryLocation location) {
        this.location = location;
    }

    public BigDecimal getMinQuantity() {
        return minQuantity;
    }

    public void setMinQuantity(BigDecimal minQuantity) {
        this.minQuantity = minQuantity;
    }

    public PantryStatus getStatus() {
        return status;
    }

    public void setStatus(PantryStatus status) {
        this.status = status;
    }

    // getters e setters gerados pela IDE
}