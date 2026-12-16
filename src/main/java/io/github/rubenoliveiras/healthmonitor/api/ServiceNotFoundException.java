package io.github.rubenoliveiras.healthmonitor.api;

public class ServiceNotFoundException extends RuntimeException {

    public ServiceNotFoundException(String name) {
        super("No monitored service named '" + name + "'");
    }
}
