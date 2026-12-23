package ru.nsu.zenin.people;

import java.util.Set;
import java.util.HashSet;
import java.util.List;
import java.util.ArrayList;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.experimental.Accessors;
import lombok.Getter;
import lombok.ToString;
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

    @ToString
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

        private Optional<Integer> expectedSiblingsNumber = Optional.empty();
        private Optional<Integer> expectedChildrenNumber = Optional.empty();

        // Merges all information from another builder.
        // Returns this
        public PersonBuilder merge(PersonBuilder other) throws InconsistentMergeException {
            other.id.ifPresent(otherId -> {
                this.id(otherId);
            });
            other.firstName.ifPresent(otherFirstName -> {
                this.firstName(otherFirstName);
            });
            other.lastName.ifPresent(otherLastName -> {
                this.lastName(otherLastName);
            });
            other.gender.ifPresent(otherGender -> {
                this.gender(otherGender);
            });
            this.spouses.addAll(other.spouses);
            this.siblings.addAll(other.siblings);
            this.children.addAll(other.children);
            this.parents.addAll(other.parents);

            other.expectedSiblingsNumber.ifPresent(otherExpectedSiblingsNumber -> {
                this.expectedSiblingsNumber(otherExpectedSiblingsNumber);
            });
            other.expectedChildrenNumber.ifPresent(otherExpectedChildrenNumber -> {
                this.expectedChildrenNumber(otherExpectedChildrenNumber);
            });

            return this;
        }

        public PersonBuilder id(PersonId id) {
            if (this.id.isPresent() && !this.id.get().equals(id)) {
                throw new InconsistentMergeException("Id differs");
            } else {
                this.id = Optional.of(id);
            }
            return this;
        }

        public PersonBuilder firstName(String firstName) {
            if (this.firstName.isPresent() && !this.firstName.get().equals(firstName)) {
                throw new InconsistentMergeException("First name differs");
            } else {
                this.firstName = Optional.of(firstName);
            }
            return this;
        }

        public PersonBuilder lastName(String lastName) {
            if (this.lastName.isPresent() && !this.lastName.get().equals(lastName)) {
                throw new InconsistentMergeException("Last name differs");
            } else {
                this.lastName = Optional.of(lastName);
            }
            return this;
        }

        public PersonBuilder gender(Gender gender) {
            if (this.gender.isPresent() && !this.gender.get().equals(gender)) {
                throw new InconsistentMergeException("Gender differs");
            } else {
                this.gender = Optional.of(gender);
            }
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

        public PersonBuilder expectedSiblingsNumber(Integer num) {
            if (this.expectedSiblingsNumber.isPresent() && !this.expectedSiblingsNumber.get().equals(num)) {
                throw new InconsistentMergeException("Expected siblings number differs");
            } else {
                this.expectedSiblingsNumber = Optional.of(num);
            }
            return this;
        }

        public PersonBuilder expectedChildrenNumber(Integer num) {
            if (this.expectedChildrenNumber.isPresent() && !this.expectedChildrenNumber.get().equals(num)) {
                throw new InconsistentMergeException("Expected children number differs");
            } else {
                this.expectedChildrenNumber = Optional.of(num);
            }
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

            expectedSiblingsNumber.ifPresent(num -> {
                if (siblings.size() != num) {
                    throw new VerificationException("Wrong amount of siblings. Expected: " + num + " got: " + siblings.size());
                }
            });
            expectedChildrenNumber.ifPresent(num -> {
                if (children.size() != num) {
                    throw new VerificationException("Wrong amount of children. Expected: " + num + " got: " + children.size());
                }
            });

            Person ret = new Person(id, name, gender, spouse, siblings, children, parents);

            return ret;
        }

        private static PersonId verifyResolved(PersonReference ref) {
            return switch (ref.key()) {
                case PersonReferenceKey.Id id -> id.id();
                case PersonReferenceKey.FullName name -> throw new UnresolvedPersonReferenceException(name);
            };
        }

        public sealed interface PersonReferenceKey {
            record Id(PersonId id) implements PersonReferenceKey {
                @Override
                public String toString() {
                    return id.val();
                }
            }

            record FullName(Person.FullName name) implements PersonReferenceKey {
                @Override
                public String toString() {
                    return name.first() + " " + name.last();
                }
            }
        }

        public record PersonReference(PersonReferenceKey key, Optional<Gender> gender) {}

        @FunctionalInterface
        public interface PersonVerifier {
            void verify(Person person) throws VerificationException;
        }
    }

    record PersonId(String val) {}

    record FullName(String first, String last) {}

    enum Gender {
        FEMALE,
        MALE;

        public Gender getOpposite() {
            return switch (this) {
                case Gender.FEMALE -> Gender.MALE;
                case Gender.MALE -> Gender.FEMALE;
            };
        }
    }
}
