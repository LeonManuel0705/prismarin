package net.prismarin.shared.network;

public final class CarrierLeftException extends IllegalStateException {

    public CarrierLeftException() {
        super("the carrier left");
    }
}
