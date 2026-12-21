package com.hartura.list;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Transient;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import org.springframework.data.annotation.Version;

@Document("lists")
@CompoundIndex(name = "household_status_created", def = "{'householdId': 1, 'status': 1, 'createdAt': -1}")
public class ShoppingList {

    @Id
    private String id;
    /** NOVO: controle de concorrência. O Mongo incrementa a cada gravação. */
    @Version
    private Long version;
    private String ownerId;
    private String householdId;
    private String name;
    private ListType type;
    private ListStatus status;
    private List<ListItem> items = new ArrayList<>();
    private Instant completedAt;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    @Transient
    private BigDecimal totalEstimated;

    public BigDecimal getTotalEstimated() {
        return totalEstimated;
    }

    public void setTotalEstimated(BigDecimal totalEstimated) {
        this.totalEstimated = totalEstimated;
    }

    public enum ListType {
        WEEKLY, MONTHLY, ONE_OFF
    }

    public enum ListStatus {
        DRAFT, ACTIVE, COMPLETED, ARCHIVED
    }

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

    public ListType getType() {
        return type;
    }

    public void setType(ListType type) {
        this.type = type;
    }

    public ListStatus getStatus() {
        return status;
    }

    public void setStatus(ListStatus status) {
        this.status = status;
    }

    public List<ListItem> getItems() {
        return items;
    }

    public void setItems(List<ListItem> items) {
        this.items = items;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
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

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

}