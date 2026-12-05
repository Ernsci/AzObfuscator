package com.example.simpleplugin;

public class SimplePlugin {

    private boolean enabled;

    public void onEnable() {
        this.enabled = true;
    }

    public void onDisable() {
        this.enabled = false;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String greet(String name) {
        return "Hello, " + name;
    }
}
