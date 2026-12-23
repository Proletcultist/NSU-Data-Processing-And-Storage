package ru.nsu.zenin.people;

import java.util.function.Function;
import java.util.Collections;
import java.util.Iterator;
import java.util.Optional;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.HashSet;
import java.util.List;
import java.util.ArrayList;
import java.util.stream.Collectors;
import ru.nsu.zenin.people.Person.FullName;
import ru.nsu.zenin.people.Person.Gender;
import ru.nsu.zenin.people.Person.PersonBuilder;
import ru.nsu.zenin.people.Person.PersonBuilder.PersonReference;
import ru.nsu.zenin.people.Person.PersonBuilder.PersonReferenceKey;
import ru.nsu.zenin.people.Person.PersonId;

public class PeopleDatabase {
    private final Map<PersonId, Person> people = new HashMap<>();

    public static PeopleDatabaseBuilder builder() {
        return new PeopleDatabaseBuilder();
    }

    public static class PeopleDatabaseBuilder {
        private final Map<PersonId, PersonBuilder> rawPeople = new HashMap<>();
        private final List<PersonBuilder> unmergedBuilders = new ArrayList<>();

        public void add(PersonBuilder builder) {
            if (builder.id().isPresent()) {
                PersonId id = builder.id().get();
                rawPeople.computeIfAbsent(id, k -> new PersonBuilder()).merge(builder);
            } else {
                unmergedBuilders.add(builder);
            }
        }

        public PeopleDatabase build() {
            int prevSize;
            do {
                prevSize = unmergedBuilders.size();
                tryResolveReferences();
                mergeByUniqueFullName();
                mergeByRelatives(PersonBuilder::siblings);
                mergeByRelatives(PersonBuilder::children);
                mergeByRelatives(PersonBuilder::spouses);
                mergeByRelatives(PersonBuilder::parents);
                mergeByInverseRelatives(PersonBuilder::spouses, PersonBuilder::spouses);
                mergeByInverseRelatives(PersonBuilder::siblings, PersonBuilder::siblings);
                mergeByInverseRelatives(PersonBuilder::parents, PersonBuilder::children);
                mergeByInverseRelatives(PersonBuilder::children, PersonBuilder::parents);
                mergeBySpouseViaChildren();
            } while (unmergedBuilders.size() < prevSize);
            mergeByExpectedCounts();

            discardRedundantBuilders();

            if (!unmergedBuilders.isEmpty()) {
                Map<FullName, List<PersonBuilder>> byName = indexByName();

                for (PersonBuilder b : unmergedBuilders) {
                    System.out.println(b.toString() + "\n");
                }

                throw new RuntimeException("Umerged builders: " + unmergedBuilders.size());
            }

            // TODO: construct db
            return new PeopleDatabase();
        }

        private void mergeByUniqueFullName() {
            Map<FullName, List<PersonBuilder>> byName = indexByName();

            Iterator<PersonBuilder> it = unmergedBuilders.iterator();
            while (it.hasNext()) {
                PersonBuilder entry = it.next();
                Optional<FullName> fullName = getFullName(entry);
                if (fullName.isEmpty()) {
                    continue;
                }

                List<PersonBuilder> matches = byName.get(fullName.get()).stream()
                    .filter(c -> isGenderCompatible(entry, c))
                    .toList();
                if (matches != null && matches.size() == 1) {
                    matches.getFirst().merge(entry);
                    it.remove();
                }
            }
        }

        private void mergeByRelatives(Function<PersonBuilder, Set<PersonReference>> relativeExtractor) {
            Map<FullName, List<PersonBuilder>> byName = indexByName();

            Iterator<PersonBuilder> it = unmergedBuilders.iterator();
            while (it.hasNext()) {
                PersonBuilder entry = it.next();
                Optional<FullName> fullName = getFullName(entry);
                Set<PersonReferenceKey> entryRelatives = relativeExtractor.apply(entry).stream()
                    .map(PersonReference::key)
                    .collect(Collectors.toSet());
                if (fullName.isEmpty() || entryRelatives.isEmpty()) {
                    continue;
                }

                List<PersonBuilder> candidates = byName.getOrDefault(fullName.get(), List.of());
                List<PersonBuilder> matches = candidates.stream()
                        .filter(c -> isGenderCompatible(entry, c))
                        .filter(candidate -> !Collections.disjoint(
                                    entryRelatives, 
                                    relativeExtractor.apply(candidate).stream()
                                        .map(PersonReference::key)
                                        .collect(Collectors.toSet())))
                        .toList();

                if (matches.size() == 1) {
                    matches.getFirst().merge(entry);
                    it.remove();
                }
            }
        }

        private void mergeByInverseRelatives(
                Function<PersonBuilder, Set<PersonReference>> entryExtractor,
                Function<PersonBuilder, Set<PersonReference>> inverseExtractor) {
            Iterator<PersonBuilder> it = unmergedBuilders.iterator();
            while (it.hasNext()) {
                PersonBuilder entry = it.next();
                Optional<FullName> fullName = getFullName(entry);
                if (fullName.isEmpty()) {
                    continue;
                }

                Set<PersonBuilder> candidates = new HashSet<>();
                for (PersonReference ref : entryExtractor.apply(entry)) {
                    if (ref.key() instanceof PersonReferenceKey.Id idKey) {
                        PersonBuilder relative = rawPeople.get(idKey.id());
                        if (relative == null) continue;

                        for (PersonReference backRef : inverseExtractor.apply(relative)) {
                            if (backRef.key() instanceof PersonReferenceKey.Id backId) {
                                PersonBuilder candidate = rawPeople.get(backId.id());
                                if (candidate != null
                                        && fullName.equals(getFullName(candidate))
                                        && isGenderCompatible(entry, candidate)) {
                                    candidates.add(candidate);
                                }
                            }
                        }
                    }
                }

                if (candidates.size() == 1) {
                    candidates.iterator().next().merge(entry);
                    it.remove();
                }
            }
        }

        private void mergeBySpouseViaChildren() {
            Map<FullName, List<PersonBuilder>> byName = indexByName();

            Iterator<PersonBuilder> it = unmergedBuilders.iterator();
            while (it.hasNext()) {
                PersonBuilder entry = it.next();
                Optional<FullName> fullName = getFullName(entry);
                if (fullName.isEmpty() || entry.spouses().isEmpty()) {
                    continue;
                }

                Set<PersonReferenceKey> spouseChildren = entry.spouses().stream()
                        .map(PersonReference::key)
                        .filter(PersonReferenceKey.Id.class::isInstance)
                        .map(PersonReferenceKey.Id.class::cast)
                        .map(idKey -> rawPeople.get(idKey.id()))
                        .filter(spouse -> spouse != null)
                        .flatMap(spouse -> spouse.children().stream())
                        .map(PersonReference::key)
                        .collect(Collectors.toSet());

                if (spouseChildren.isEmpty()) {
                    continue;
                }

                List<PersonBuilder> candidates = byName.getOrDefault(fullName.get(), List.of());
                List<PersonBuilder> matches = candidates.stream()
                        .filter(candidate -> isGenderCompatible(entry, candidate))
                        .filter(candidate -> !Collections.disjoint(
                                spouseChildren,
                                candidate.children().stream()
                                        .map(PersonReference::key)
                                        .collect(Collectors.toSet())))
                        .toList();

                if (matches.size() == 1) {
                    matches.getFirst().merge(entry);
                    it.remove();
                }
            }
        }

        // Call it only as the very last merge step, it can produce errors otherwise
        private void mergeByExpectedCounts() {
            Map<FullName, List<PersonBuilder>> byName = indexByName();

            Iterator<PersonBuilder> it = unmergedBuilders.iterator();
            while (it.hasNext()) {
                PersonBuilder entry = it.next();
                Optional<FullName> fullName = getFullName(entry);
                if (fullName.isEmpty()
                        || (entry.expectedSiblingsNumber().isEmpty() && entry.expectedChildrenNumber().isEmpty())) {
                    continue;
                }

                List<PersonBuilder> candidates = byName.getOrDefault(fullName.get(), List.of());
                List<PersonBuilder> matches = candidates.stream()
                        .filter(c -> isGenderCompatible(entry, c))
                        .filter(c -> entry.expectedSiblingsNumber()
                                .map(n -> c.siblings().size() == n)
                                .orElse(true))
                        .filter(c -> entry.expectedChildrenNumber()
                                .map(n -> c.children().size() == n)
                                .orElse(true))
                        .toList();

                if (matches.size() == 1) {
                    matches.getFirst().merge(entry);
                    it.remove();
                }
            }
        }

        private void discardRedundantBuilders() {
            Map<FullName, List<PersonBuilder>> byName = indexByName();

            Iterator<PersonBuilder> it = unmergedBuilders.iterator();
            while (it.hasNext()) {
                PersonBuilder entry = it.next();
                Optional<FullName> fullName = getFullName(entry);
                if (fullName.isEmpty()) {
                    continue;
                }

                boolean hasNoRelatives = entry.spouses().isEmpty()
                        && entry.siblings().isEmpty()
                        && entry.children().isEmpty()
                        && entry.parents().isEmpty();

                List<PersonBuilder> candidates = byName.getOrDefault(fullName.get(), List.of());
                if (!hasNoRelatives || candidates.isEmpty()) {
                    continue;
                }

                boolean redundantForAll = candidates.stream().allMatch(c ->
                        (entry.gender().isEmpty() || entry.gender().equals(c.gender()))
                        && entry.expectedSiblingsNumber().map(n -> c.siblings().size() == n).orElse(true)
                        && entry.expectedChildrenNumber().map(n -> c.children().size() == n).orElse(true));

                if (redundantForAll) {
                    it.remove();
                }
            }
        }

        private void tryResolveReferences() {
            Map<FullName, List<PersonBuilder>> byName = indexByName();

            for (PersonBuilder person : rawPeople.values()) {
                tryResolveReferences(person.spouses(), byName);
                tryResolveReferences(person.parents(), byName);
                tryResolveReferences(person.siblings(), byName);
                tryResolveReferences(person.children(), byName);
            }
            for (PersonBuilder person : unmergedBuilders) {
                tryResolveReferences(person.spouses(), byName);
                tryResolveReferences(person.parents(), byName);
                tryResolveReferences(person.siblings(), byName);
                tryResolveReferences(person.children(), byName);
            }
        }

        private void tryResolveReferences(Set<PersonReference> refs, Map<FullName, List<PersonBuilder>> byName) {
            Set<PersonReference> resolved = refs.stream()
                .map(ref -> tryResolveReference(ref, byName))
                .collect(Collectors.toSet());
            refs.clear();
            refs.addAll(resolved);
        }

        private PersonReference tryResolveReference(PersonReference ref, Map<FullName, List<PersonBuilder>> byName) {
            Optional<PersonReferenceKey.Id> resolvedKey = switch (ref.key()) {
                case PersonReferenceKey.Id idRef -> Optional.of(idRef);
                case PersonReferenceKey.FullName nameRef -> {
                    List<PersonBuilder> matches = byName.get(nameRef.name());
                    if (matches != null && matches.size() == 1) {
                        yield Optional.of(new PersonReferenceKey.Id(matches.getFirst().id().orElseThrow()));
                    } else {
                        yield Optional.empty();
                    }
                }
            };

            return resolvedKey
                .map(key -> {
                    PersonBuilder target = rawPeople.get(key.id());

                    if (target != null && ref.gender().isPresent()) {
                        target.gender(ref.gender().get());
                    }

                    return new PersonReference(key, ref.gender());
                })
                .orElse(ref);
        }

        private Map<FullName, List<PersonBuilder>> indexByName() {
            Map<FullName, List<PersonBuilder>> index = new HashMap<>();
            for (PersonBuilder builder : rawPeople.values()) {
                getFullName(builder).ifPresent(name ->
                        index.computeIfAbsent(name, k -> new ArrayList<>()).add(builder));
            }
            return index;
        }

        private static boolean isGenderCompatible(PersonBuilder a, PersonBuilder b) {
            return a.gender().isEmpty()
                || b.gender().isEmpty()
                || a.gender().equals(b.gender());
        }

        private static Optional<FullName> getFullName(PersonBuilder builder) {
            if (builder.firstName().isPresent() && builder.lastName().isPresent()) {
                return Optional.of(new FullName(builder.firstName().get(), builder.lastName().get()));
            }
            return Optional.empty();
        }
    }
}
