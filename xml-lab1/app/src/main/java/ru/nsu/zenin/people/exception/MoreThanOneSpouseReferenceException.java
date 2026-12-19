package ru.nsu.zenin.people.exception;

public class MoreThanOneSpouseReferenceException extends RuntimeException {
    public MoreThanOneSpouseReferenceException() {
        super("Nore than one spouse reference");
    }
}
