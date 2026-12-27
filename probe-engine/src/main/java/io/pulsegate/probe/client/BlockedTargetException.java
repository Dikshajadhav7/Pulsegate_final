package io.pulsegate.probe.client;

import java.io.IOException;

public class BlockedTargetException extends IOException {

    public BlockedTargetException(String message) {
        super(message);
    }
}
