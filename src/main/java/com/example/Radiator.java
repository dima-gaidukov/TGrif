package com.example;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class Radiator {
    private final String model;
    private final String connection;
    private final int sections;
    private final int centerDistance;
    private String id;
    private String type;
    private LocalDateTime orderTime;
    private String color;
    private double price;
    private double heatOutput;// теплоотдача одной секции в Ваттах

    public Radiator withSections(int newSections) {
        // Пересчитываем цену пропорционально количеству секций
        double newPrice = (this.price / this.sections) * newSections;

        return new Radiator(
                this.model,
                this.connection,
                newSections, // новое количество секций
                this.centerDistance,
                this.id,
                this.type,
                this.color,
                this.orderTime,
                newPrice, // пересчитанная цена
                this.heatOutput // теплоотдача одной секции остаётся прежней
        );
    }

    public double getTotalPower() {
        return heatOutput * sections;
    }

    public Radiator(String model, String connection, int sections,
                    int centerDistance, String id, String type,String color, LocalDateTime orderTime,double price, double heatOutput) {
        this.model = model;
        this.connection = connection;
        this.sections = sections;
        this.centerDistance = centerDistance;
        this.id = id;
        this.type = type;
        this.orderTime = orderTime;
        this.color = color;
        this.price = price;
        this.heatOutput = heatOutput;

    }



    public double getHeatOutput() {
        return heatOutput;
    }

    public void setHeatOutput(double heatOutput) {
        this.heatOutput = heatOutput;
    }

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = color;
    }

    public LocalDateTime getOrderTime() {
        return orderTime;
    }

    public void setOrderTime(LocalDateTime orderTime) {
        this.orderTime = orderTime;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getModel() {
        return model;
    }

    public String getConnection() {
        return connection;
    }

    public int getSections() {
        return sections;
    }

    public int getCenterDistance() {
        return centerDistance;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public double getPrice() {
        return price;
    }

    public void setPrice(double price) {
        this.price = price;
    }

    @Override
    public String toString() {
        String orderTimeStr = (orderTime != null) ? orderTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) : "не указан";
        return String.format(
                "Rifar %s\n- Подключение: %s\n- Секций: %d\n- Межосевое расст.: %d мм\n- Цвет: %s\n- Время заказа: %s",
                model, connection, sections, centerDistance, color, orderTimeStr
        );
    }

}
