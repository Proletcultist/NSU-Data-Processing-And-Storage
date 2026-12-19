package ru.nsu.zenin.people;

import java.util.Set;
import java.util.HashSet;
import java.util.List;
import java.util.ArrayList;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.experimental.Accessors;
import lombok.Setter;
import lombok.Getter;
import ru.nsu.zenin.people.exception.InconsistentMergeException;
import ru.nsu.zenin.people.exception.RequiredFieldIsAbsentException;
import ru.nsu.zenin.people.exception.UnresolvedPersonReferenceException;
import ru.nsu.zenin.people.exception.VerificationException;

public record Person(
    PersonId id,
    FullName name,
    Gender gender,
    Optional<PersonId> spouse,
    Set<PersonId> siblings,
    Set<PersonId> children,
    Set<PersonId> parents
) {

    @Getter
    @Setter
    @Accessors(fluent = true)
    public class PersonBuilder {
        private Optional<PersonId> id = Optional.empty();
        private Optional<FullName> name = Optional.empty();
        private Optional<Gender> gender = Optional.empty();
        private Optional<PersonReference> spouse = Optional.empty();
        private Set<PersonReference> siblings = new HashSet<>();
        private Set<PersonReference> children = new HashSet<>();
        private Set<PersonReference> parents = new HashSet<>();

        private List<PersonVerifier> verifiers = new ArrayList<>();

        // Merges all information from another builder.
        // Returns this
        public PersonBuilder merge(PersonBuilder other) throws InconsistentMergeException {
            other.id.ifPresent(otherId -> {
                if (this.id.isPresent() && this.id.get() != otherId) {
                    throw new InconsistentMergeException("Id differs");
                } else {
                    this.id = Optional.of(otherId);
                }
            });
            other.name.ifPresent(otherName -> {
                if (this.name.isPresent() && this.name.get() != otherName) {
                    throw new InconsistentMergeException("Name differs");
                } else {
                    this.name = Optional.of(otherName);
                }
            });
            other.gender.ifPresent(otherGender -> {
                if (this.gender.isPresent() && this.gender.get() != otherGender) {
                    throw new InconsistentMergeException("Gender differs");
                } else {
                    this.gender = Optional.of(otherGender);
                }
            });
            other.spouse.ifPresent(otherSpouse -> {
                if (this.spouse.isPresent() && this.spouse.get() != otherSpouse) {
                    throw new InconsistentMergeException("Spouse differs");
                } else {
                    this.spouse = Optional.of(otherSpouse);
                }
            });
            this.siblings.addAll(other.siblings);
            this.children.addAll(other.children);
            this.parents.addAll(other.parents);

            return this;
        }

        public Person build() throws RequiredFieldIsAbsentException, UnresolvedPersonReferenceException {
            PersonId id = this.id.orElseThrow(() -> new RequiredFieldIsAbsentException("id"));
            FullName name = this.name.orElseThrow(() -> new RequiredFieldIsAbsentException("name"));
            Gender gender = this.gender.orElseThrow(() -> new RequiredFieldIsAbsentException("gender"));
            Optional<PersonId> spouse = this.spouse.map(PersonBuilder::verifyResolved);
            Set<PersonId> siblings = this.siblings.stream()
                                        .map(PersonBuilder::verifyResolved)
                                        .collect(Collectors.toSet());
            Set<PersonId> children = this.children.stream()
                                        .map(PersonBuilder::verifyResolved)
                                        .collect(Collectors.toSet());
            Set<PersonId> parents = this.parents.stream()
                                        .map(PersonBuilder::verifyResolved)
                                        .collect(Collectors.toSet());

            Person ret = new Person(id, name, gender, spouse, siblings, children, parents);

            for (PersonVerifier ver : verifiers) {
                ver.verify(ret);
            }

            return ret;
        }

        private static PersonId verifyResolved(PersonReference ref) {
            return switch (ref) {
                case PersonReference.Id id -> id.id();
                case PersonReference.FullName name -> throw new UnresolvedPersonReferenceException(name);
            };
        }

        public sealed interface PersonReference {
            record Id(PersonId id) implements PersonReference {
                @Override
                public String toString() {
                    return id.val();
                }
            }
            record FullName(Person.FullName name) implements PersonReference {
                @Override
                public String toString() {
                    return name.first() + " " + name.last();
                }
            }
        }

        @FunctionalInterface
        public interface PersonVerifier {
            void verify(Person person) throws VerificationException;
        }
    }

    record PersonId(String val) {}

    record FullName(String first, String last) {}

    enum Gender {
        FEMALE,
        MALE,
    }
}
