package ru.nsu.zenin.people.exception;

import ru.nsu.zenin.people.Person;

public class UnresolvedPersonReferenceException extends RuntimeException {
    public UnresolvedPersonReferenceException(Person.PersonBuilder.PersonReferenceKey.FullName ref) {
        super(ref.toString());
    }
}
