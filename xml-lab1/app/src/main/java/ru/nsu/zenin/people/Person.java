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
import ru.nsu.zenin.people.exception.MoreThanOneSpouseReferenceException;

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
    @Accessors(fluent = true)
    public static class PersonBuilder {
        private Optional<PersonId> id = Optional.empty();
        private Optional<String> firstName = Optional.empty();
        private Optional<String> lastName = Optional.empty();
        private Optional<Gender> gender = Optional.empty();
        private Set<PersonReference> spouses = new HashSet<>();
        private Set<PersonReference> siblings = new HashSet<>();
        private Set<PersonReference> children = new HashSet<>();
        private Set<PersonReference> parents = new HashSet<>();

        private List<PersonVerifier> verifiers = new ArrayList<>();

        // Merges all information from another builder.
        // Returns this
        public PersonBuilder merge(PersonBuilder other) throws InconsistentMergeException {
            other.id.ifPresent(otherId -> {
                if (this.id.isPresent() && !this.id.get().equals(otherId)) {
                    throw new InconsistentMergeException("Id differs");
                } else {
                    this.id = Optional.of(otherId);
                }
            });
            other.firstName.ifPresent(otherFirstName -> {
                if (this.firstName.isPresent() && !this.firstName.get().equals(otherFirstName)) {
                    throw new InconsistentMergeException("First name differs");
                } else {
                    this.firstName = Optional.of(otherFirstName);
                }
            });
            other.lastName.ifPresent(otherLastName -> {
                if (this.lastName.isPresent() && !this.lastName.get().equals(otherLastName)) {
                    throw new InconsistentMergeException("Last name differs");
                } else {
                    this.lastName = Optional.of(otherLastName);
                }
            });
            other.gender.ifPresent(otherGender -> {
                if (this.gender.isPresent() && !this.gender.get().equals(otherGender)) {
                    throw new InconsistentMergeException("Gender differs");
                } else {
                    this.gender = Optional.of(otherGender);
                }
            });
            this.spouses.addAll(other.spouses);
            this.siblings.addAll(other.siblings);
            this.children.addAll(other.children);
            this.parents.addAll(other.parents);
            this.verifiers.addAll(other.verifiers);

            return this;
        }

        public PersonBuilder id(PersonId id) {
            this.id = Optional.of(id);
            return this;
        }

        public PersonBuilder firstName(String firstName) {
            this.firstName = Optional.of(firstName);
            return this;
        }

        public PersonBuilder lastName(String lastName) {
            this.lastName = Optional.of(lastName);
            return this;
        }

        public PersonBuilder gender(Gender gender) {
            this.gender = Optional.of(gender);
            return this;
        }

        public PersonBuilder addSpouse(PersonReference ref) {
            this.spouses.add(ref);
            return this;
        }

        public PersonBuilder addSibling(PersonReference ref) {
            this.siblings.add(ref);
            return this;
        }

        public PersonBuilder addChild(PersonReference ref) {
            this.children.add(ref);
            return this;
        }

        public PersonBuilder addParent(PersonReference ref) {
            this.parents.add(ref);
            return this;
        }

        public PersonBuilder addVerifier(PersonVerifier ver) {
            this.verifiers.add(ver);
            return this;
        }

        public Person build() throws RequiredFieldIsAbsentException, UnresolvedPersonReferenceException {
            PersonId id = this.id.orElseThrow(() -> new RequiredFieldIsAbsentException("id"));
            FullName name = new FullName(
                                    this.firstName.orElseThrow(() -> new RequiredFieldIsAbsentException("firstName")),
                                    this.lastName.orElseThrow(() -> new RequiredFieldIsAbsentException("lastName")));
            Gender gender = this.gender.orElseThrow(() -> new RequiredFieldIsAbsentException("gender"));

            Set<PersonId> resolvedSpouses = this.spouses.stream()
                .map(PersonBuilder::verifyResolved)
                .collect(Collectors.toSet());
            Optional<PersonId> spouse = switch (resolvedSpouses.size()) {
                case 0 -> Optional.empty();
                case 1 -> Optional.of(resolvedSpouses.iterator().next());
                default -> throw new MoreThanOneSpouseReferenceException();
            };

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
            record Id(PersonId id, Optional<Gender> gender) implements PersonReference {
                @Override
                public String toString() {
                    return id.val();
                }
            }
            record FullName(Person.FullName name, Optional<Gender> gender) implements PersonReference {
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
