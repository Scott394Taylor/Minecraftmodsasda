package com.aexm.demo;

public class Callers {
    void go(Svc svc, Ctor c) {
        svc.barter("a", "b");
        svc.view("k");
        Ctor made = new Ctor("x");
        int lim = Svc.LIMIT;
    }
}
