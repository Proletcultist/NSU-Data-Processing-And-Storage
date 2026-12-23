package ru.nsu.zenin.people;

import java.util.function.Function;
import java.util.Collections;
import java.util.stream.Stream;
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
import lombok.Getter;

public class PeopleDatabase {
    @Getter
    private final Map<PersonId, Person> people;

    public PeopleDatabase(Map<PersonId, Person> people) {
        this.people = people;
    }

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
                mergeByRelatives(ReferenceKind.SIBLING);
                mergeByRelatives(ReferenceKind.CHILD);
                mergeByRelatives(ReferenceKind.SPOUSE);
                mergeByRelatives(ReferenceKind.PARENT);
                mergeByInverseRelatives(ReferenceKind.SIBLING);
                mergeByInverseRelatives(ReferenceKind.CHILD);
                mergeByInverseRelatives(ReferenceKind.SPOUSE);
                mergeByInverseRelatives(ReferenceKind.PARENT);
                mergeBySpouseViaChildren();
            } while (unmergedBuilders.size() < prevSize);

            mergeByExpectedCounts();

            discardRedundantBuilders();

            if (!unmergedBuilders.isEmpty()) {
                for (PersonBuilder b : unmergedBuilders) {
                    System.out.println(b.toString() + "\n");
                }

                throw new RuntimeException("Umerged builders: " + unmergedBuilders.size());
            }

            int unbuilt = 0;
            Map<PersonId, Person> people = new HashMap<>();
            for (var entry : rawPeople.entrySet()) {
                try {
                    people.put(entry.getKey(), entry.getValue().build());
                } catch (Exception e) {
                    System.out.println("Unbuilt: " + entry.getValue());
                    unbuilt++;
                }
            }
            if (unbuilt != 0) {
                throw new RuntimeException("Unbuilt people: " + unbuilt);
            }

            return new PeopleDatabase(people);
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

                List<PersonBuilder> matches = byName.getOrDefault(fullName.get(), List.of()).stream()
                    .filter(c -> isGenderCompatible(entry, c))
                    .toList();
                if (matches.size() == 1) {
                    matches.getFirst().merge(entry);
                    it.remove();
                }
            }
        }

        private void mergeByRelatives(ReferenceKind relKind) {
            Map<FullName, List<PersonBuilder>> byName = indexByName();

            Iterator<PersonBuilder> it = unmergedBuilders.iterator();
            while (it.hasNext()) {
                PersonBuilder entry = it.next();
                Optional<FullName> fullName = getFullName(entry);
                Set<PersonReferenceKey> entryRelatives = relKind.refsOf(entry).stream()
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
                                    relKind.refsOf(candidate).stream()
                                        .map(PersonReference::key)
                                        .collect(Collectors.toSet())))
                        .toList();

                if (matches.size() == 1) {
                    matches.getFirst().merge(entry);
                    it.remove();
                }
            }
        }

        private void mergeByInverseRelatives(ReferenceKind forwardRelKind) {
            Iterator<PersonBuilder> it = unmergedBuilders.iterator();
            while (it.hasNext()) {
                PersonBuilder entry = it.next();
                Optional<FullName> fullName = getFullName(entry);
                if (fullName.isEmpty()) {
                    continue;
                }

                Set<PersonBuilder> candidates = new HashSet<>();
                for (PersonReference ref : forwardRelKind.refsOf(entry)) {
                    if (ref.key() instanceof PersonReferenceKey.Id idKey) {
                        PersonBuilder relative = rawPeople.get(idKey.id());
                        if (relative == null) continue;

                        for (PersonReference backRef : forwardRelKind.inverseRefsOf(relative)) {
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
                                .map(n -> extractIds(c.siblings()).size() == n)
                                .orElse(true))
                        .filter(c -> entry.expectedChildrenNumber()
                                .map(n -> extractIds(c.children()).size() == n)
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
                        isGenderCompatible(c, entry)
                        && entry.expectedSiblingsNumber().map(n -> extractIds(c.siblings()).size() == n).orElse(true)
                        && entry.expectedChildrenNumber().map(n -> extractIds(c.children()).size() == n).orElse(true));

                if (redundantForAll) {
                    it.remove();
                }
            }
        }

        private void tryResolveReferences() {
            Map<FullName, List<PersonBuilder>> byName = indexByName();
            int prevUnresolved;
            int unresolved = countUnresolvedReferences();

            do {
                prevUnresolved = unresolved;
                for (PersonBuilder person : rawPeople.values()) {
                    for (ReferenceKind refKind : ReferenceKind.values()) {
                        tryResolveReferences(person, refKind, byName);
                    }
                }
                for (PersonBuilder person : unmergedBuilders) {
                    for (ReferenceKind refKind : ReferenceKind.values()) {
                        tryResolveReferences(person, refKind, byName);
                    }
                }
                unresolved = countUnresolvedReferences();
            } while (unresolved < prevUnresolved);
        }

        private void tryResolveReferences(PersonBuilder owner, ReferenceKind refKind, Map<FullName, List<PersonBuilder>> byName) {
            Set<PersonReference> refs = refKind.refsOf(owner);

            Set<PersonReference> resolved = refs.stream()
                .map(ref -> tryResolveReference(owner, ref, refKind, byName))
                .collect(Collectors.toSet());
            refs.clear();
            refs.addAll(resolved);
        }

        private PersonReference tryResolveReference(
                PersonBuilder owner,
                PersonReference ref,
                ReferenceKind kind,
                Map<FullName, List<PersonBuilder>> byName
        ) {
            Optional<PersonReferenceKey.Id> resolvedKey = switch (ref.key()) {
                case PersonReferenceKey.Id idRef -> Optional.of(idRef);
                case PersonReferenceKey.FullName nameRef -> {
                    Stream<PersonBuilder> matchesStream = byName.getOrDefault(nameRef.name(), List.of()).stream()
                        .filter(c -> ref.gender().isEmpty() ||
                                     c.gender().isEmpty() ||
                                     c.gender().equals(ref.gender()))
                        .filter(c -> owner.id().isEmpty() || !owner.id().equals(c.id()))
                        .filter(c -> satisfiesCapacity(owner.id(), kind, c))
                        .filter(c -> c.id().map(id -> !isInOtherRelationOf(owner, kind, id)).orElse(true));
                    if (kind.equals(ReferenceKind.SPOUSE) && owner.gender().isPresent()) {
                        matchesStream = matchesStream.filter(c -> 
                                c.gender().isEmpty() ||
                                c.gender().get().equals(owner.gender().get().getOpposite()));
                    }
                    List<PersonBuilder> matches = matchesStream.toList();
                    if (matches.size() == 1) {
                        yield Optional.of(new PersonReferenceKey.Id(matches.getFirst().id().orElseThrow()));
                    }

                    if (owner.id().isPresent()) {
                        List<PersonBuilder> narrowedMatches = matches.stream()
                            .filter(c -> extractIds(kind.inverseRefsOf(c)).contains(owner.id().get()))
                            .toList();
                        if (narrowedMatches.size() == 1) {
                            yield Optional.of(new PersonReferenceKey.Id(narrowedMatches.getFirst().id().orElseThrow()));
                        }
                    }
                     
                    yield Optional.empty();
                }
            };

            return resolvedKey
                .map(key -> {
                    PersonBuilder target = rawPeople.get(key.id());
                    if (target == null) {
                        return new PersonReference(key, ref.gender());
                    }

                    ref.gender().ifPresent(target::gender);
                    addBackReference(owner, kind, target);

                    return new PersonReference(key, target.gender());
                })
                .orElse(ref);
        }

        private boolean satisfiesCapacity(Optional<PersonId> ownerId, ReferenceKind refKind, PersonBuilder candidate) {
            Set<PersonId> inverseIds = extractIds(refKind.inverseRefsOf(candidate));
            boolean alreadyLinked = ownerId.isPresent() && inverseIds.contains(ownerId.get());

            return switch (refKind) {
                case SPOUSE -> ownerId.isEmpty() || alreadyLinked || inverseIds.isEmpty();
                case PARENT -> candidate.expectedChildrenNumber()
                        .map(max -> alreadyLinked || max > 0 && (ownerId.isEmpty() || inverseIds.size() < max))
                        .orElse(true);
                case SIBLING -> candidate.expectedSiblingsNumber()
                        .map(max -> alreadyLinked || max > 0 && (ownerId.isEmpty() || inverseIds.size() < max))
                        .orElse(true);
                case CHILD -> ownerId.isEmpty() || alreadyLinked || inverseIds.size() < 2;
            };
        }

        private int countUnresolvedReferences() {
            int count = 0;
            for (PersonBuilder person : rawPeople.values()) {
                for (ReferenceKind refKind : ReferenceKind.values()) {
                    for (PersonReference ref : refKind.refsOf(person)) {
                        if (ref.key() instanceof PersonReferenceKey.FullName) {
                            count++;
                        }
                    }
                }
            }
            for (PersonBuilder person : unmergedBuilders) {
                for (ReferenceKind refKind : ReferenceKind.values()) {
                    for (PersonReference ref : refKind.refsOf(person)) {
                        if (ref.key() instanceof PersonReferenceKey.FullName) {
                            count++;
                        }
                    }
                }
            }
            return count;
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

        private void addBackReference(PersonBuilder owner, ReferenceKind refKind, PersonBuilder target) {
            if (owner.id().isEmpty() || owner.id().equals(target.id())) {
                return;
            }

            PersonReferenceKey.Id backKey = new PersonReferenceKey.Id(owner.id().get());
            Set<PersonReference> inverseRefs = refKind.inverseRefsOf(target);

            List<PersonReference> existing = inverseRefs.stream()
                    .filter(r -> r.key().equals(backKey))
                    .toList();

            if (existing.size() == 1 && existing.getFirst().gender().equals(owner.gender())) {
                return;
            }

            for (PersonReference prev : existing) {
                prev.gender().ifPresent(owner::gender);
            }

            inverseRefs.removeAll(existing);
            inverseRefs.add(new PersonReference(backKey, owner.gender()));
        }

        private static Set<PersonId> extractIds(Set<PersonReference> refs) {
            return refs.stream()
                    .map(PersonReference::key)
                    .filter(PersonReferenceKey.Id.class::isInstance)
                    .map(PersonReferenceKey.Id.class::cast)
                    .map(PersonReferenceKey.Id::id)
                    .collect(Collectors.toSet());
        }

        private static boolean isInOtherRelationOf(PersonBuilder owner, ReferenceKind refKind, PersonId candidateId) {
            for (ReferenceKind otherRefKind : ReferenceKind.values()) {
                if (otherRefKind != refKind && extractIds(otherRefKind.refsOf(owner)).contains(candidateId)) {
                    return true;
                }
            }
            return false;
        }

        private enum ReferenceKind {
            SPOUSE,
            SIBLING,
            PARENT,
            CHILD;

            Set<PersonReference> refsOf(PersonBuilder person) {
                return switch (this) {
                    case SPOUSE -> person.spouses();
                    case SIBLING -> person.siblings();
                    case PARENT -> person.parents();
                    case CHILD -> person.children();
                };
            }

            Set<PersonReference> inverseRefsOf(PersonBuilder candidate) {
                return switch (this) {
                    case SPOUSE -> candidate.spouses();
                    case SIBLING -> candidate.siblings();
                    case PARENT -> candidate.children();
                    case CHILD -> candidate.parents();
                };
            }
        }
    }
}
