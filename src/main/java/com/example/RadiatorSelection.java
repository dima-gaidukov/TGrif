package com.example;

public class RadiatorSelection {
    private Radiator radiator;
    private int quantity;



    public RadiatorSelection(Radiator radiator, int quantity) {
        this.radiator = radiator;
        this.quantity = quantity;

    }

    public Radiator getRadiator() {
        return radiator;
    }

    public int getQuantity() {
        return quantity;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }

    @Override
    public String toString() {
        return radiator.toString() + " (количество: " + quantity + ")";
    }

}