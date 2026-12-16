package io.github.rubenoliveiras.healthmonitor.api;

public class CheckRunInProgressException extends RuntimeException {

    public CheckRunInProgressException() {
        super("A check run is already in progress; try again in a few seconds");
    }
}
