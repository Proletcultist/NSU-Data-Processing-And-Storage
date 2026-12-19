package ru.nsu.zenin.people.exception;

public class RequiredFieldIsAbsentException extends RuntimeException {
    public RequiredFieldIsAbsentException(String fieldName) {
        super("No " + fieldName + " provided");
    }
}
