package com.maahi.com.orderdesk.model;

public class DemoObject {
    final String hi;

    DemoObject() {
        this.hi = "HI i can talk to u on '/api/v1/ask' path  ";
    }

    public static DemoObject value() {
        return new DemoObject();
    }

    public String getHi() {
        return hi;
    }
}
