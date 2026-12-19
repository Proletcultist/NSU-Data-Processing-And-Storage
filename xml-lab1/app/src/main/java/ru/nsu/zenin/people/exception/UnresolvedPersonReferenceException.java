package ru.nsu.zenin.people.exception;

import ru.nsu.zenin.people.Person;

public class UnresolvedPersonReferenceException extends RuntimeException {
    private final Person.PersonBuilder.PersonReference.FullName ref;

    public UnresolvedPersonReferenceException(Person.PersonBuilder.PersonReference.FullName ref) {
        super(ref.toString());

        this.ref = ref;
    }
}
