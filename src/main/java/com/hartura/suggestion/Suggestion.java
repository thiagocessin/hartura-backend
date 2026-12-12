package com.hartura.suggestion;

import java.math.BigDecimal;
import java.time.Instant;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("suggestion_events")
@CompoundIndex(name = "household_name_action", def = "{'householdId': 1, 'normalizedName': 1, 'action': 1}")
@CompoundIndex(name = "household_dismissed_until", def = "{'householdId': 1, 'dismissedUntil': 1}")
public class Suggestion {

    @Id
    private String id;
    private String ownerId;
    private String householdId;
    private String pantryItemId;
    private String itemName;
    private String normalizedName;
    private SuggestionRule rule;
    private SuggestionAction action = SuggestionAction.SHOWN;
    private BigDecimal suggestedQuantity;
    private String unit;
    private String category;
    private String message;
    private String reason;
    private Instant shownAt;
    private Instant actedAt;
    private Instant dismissedUntil;

    @CreatedDate
    private Instant createdAt;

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

    public String getPantryItemId() {
        return pantryItemId;
    }

    public void setPantryItemId(String pantryItemId) {
        this.pantryItemId = pantryItemId;
    }

    public String getItemName() {
        return itemName;
    }

    public void setItemName(String itemName) {
        this.itemName = itemName;
    }

    public String getNormalizedName() {
        return normalizedName;
    }

    public void setNormalizedName(String normalizedName) {
        this.normalizedName = normalizedName;
    }

    public SuggestionRule getRule() {
        return rule;
    }

    public void setRule(SuggestionRule rule) {
        this.rule = rule;
    }

    public SuggestionAction getAction() {
        return action;
    }

    public void setAction(SuggestionAction action) {
        this.action = action;
    }

    public BigDecimal getSuggestedQuantity() {
        return suggestedQuantity;
    }

    public void setSuggestedQuantity(BigDecimal suggestedQuantity) {
        this.suggestedQuantity = suggestedQuantity;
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

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Instant getShownAt() {
        return shownAt;
    }

    public void setShownAt(Instant shownAt) {
        this.shownAt = shownAt;
    }

    public Instant getActedAt() {
        return actedAt;
    }

    public void setActedAt(Instant actedAt) {
        this.actedAt = actedAt;
    }

    public Instant getDismissedUntil() {
        return dismissedUntil;
    }

    public void setDismissedUntil(Instant dismissedUntil) {
        this.dismissedUntil = dismissedUntil;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}