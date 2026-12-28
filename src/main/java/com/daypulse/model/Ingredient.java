package com.daypulse.model;

import com.daypulse.logic.FractionFormatter;

/**
 * Normalized structured recipe ingredient produced by {@link IngredientParser}.
 */
public record Ingredient(
        String rawText,
        Double quantity,
        CookingUnit unit,
        String name,
        String notes) {

    public boolean hasNumericQuantity() {
        return quantity != null && quantity > 0.0 && Double.isFinite(quantity);
    }

    public String displayText() {
        StringBuilder sb = new StringBuilder();
        if (hasNumericQuantity()) {
            String formattedQty = FractionFormatter.format(quantity, unit);
            if (!formattedQty.isBlank()) {
                sb.append(formattedQty);
            }
            if (unit != null) {
                String unitLabel = unit.formatForQuantity(quantity);
                if (!unitLabel.isBlank()) {
                    if (!sb.isEmpty()) {
                        sb.append(' ');
                    }
                    sb.append(unitLabel);
                }
            }
        }
        if (name != null && !name.isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(name);
        }
        if (notes != null && !notes.isBlank()) {
            sb.append(" (").append(notes).append(')');
        }
        if (!sb.isEmpty()) {
            return sb.toString();
        }
        if (rawText == null) {
            return "";
        }
        return rawText;
    }
}
