package com.example;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class UserFilterState {
    private Map<String, String> filters = new HashMap<>();
    private List<RadiatorSelection> selectedRadiators = new ArrayList<>();
    private String calculatorStep; // "area", "height"
    private double calculatorArea;
    private double calculatorHeight;

    public String getCalculatorStep() {
        return calculatorStep;
    }

    public void setCalculatorStep(String calculatorStep) {
        this.calculatorStep = calculatorStep;
    }

    public double getCalculatorArea() {
        return calculatorArea;
    }

    public void setCalculatorArea(double calculatorArea) {
        this.calculatorArea = calculatorArea;
    }

    public double getCalculatorHeight() {
        return calculatorHeight;
    }

    public void setCalculatorHeight(double calculatorHeight) {
        this.calculatorHeight = calculatorHeight;
    }

    public boolean hasFilter(String key) {
        return filters.containsKey(key);
    }// Добавь эту строку

    public void setFilter(String key, String value) {
        // Если выбрано "Все", то не добавляем фильтр
        if (!"Все".equals(value)) {
            filters.put(key, value);
        } else {
            filters.remove(key);
        }
    }

    public String getFilter(String key) {
        return filters.get(key);
    }

    public Map<String, String> getFilters() {
        return filters;
    }

    public void reset() {
        filters.clear();

    }

    public List<RadiatorSelection> getSelectedRadiators() {
        return selectedRadiators;
    }

    public void addRadiatorSelection(RadiatorSelection selection) {
        selectedRadiators.add(selection);
    }

    public void clearFilters() {
        this.filters.clear(); // или установите фильтры в null/по умолчанию
//        this.selectedRadiators = new ArrayList<>(); // если нужно очистить выбранные радиаторы
    }

    public void clearAll() {
        this.filters.clear();
        this.selectedRadiators = new ArrayList<>();
    }

    private String comment;
    private long lastMessageId;

    // + геттеры и сеттеры
    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public long getLastMessageId() {
        return lastMessageId;
    }

    public void setLastMessageId(long lastMessageId) {
        this.lastMessageId = lastMessageId;
    }


}