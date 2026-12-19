package ru.nsu.zenin.people;

import java.util.Optional;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import ru.nsu.zenin.people.exception.VerificationException;

public class PeopleReader implements AutoCloseable {
    private final XMLStreamReader reader;

    public PeopleReader(XMLStreamReader reader) throws XMLStreamException {
        this.reader = reader;

        for (; reader.hasNext(); reader.next()) {
            int event = reader.getEventType();
            if (event == XMLStreamConstants.START_ELEMENT) {
                break;
            }
        }
        if (reader.getEventType() != XMLStreamConstants.START_ELEMENT || !reader.getLocalName().equals("people")) {
            throw new RuntimeException("No root element");
        }
    }

    @Override
    public void close() throws Exception {
        reader.close();
    }

    public Optional<Person.PersonBuilder> next() throws XMLStreamException {
        for (reader.next(); reader.hasNext(); reader.next()) {
            if (reader.getEventType() == XMLStreamConstants.END_ELEMENT) {
                return Optional.empty();
            } else if (reader.getEventType() == XMLStreamConstants.START_ELEMENT) {
                if (!reader.getLocalName().equals("person")) {
                    throw new RuntimeException("Unexpected tag: " + reader.getLocalName());
                } else {
                    break;
                }
            }
        }
        if (!reader.hasNext()) {
            return Optional.empty();
        }

        Person.PersonBuilder personBuilder = new Person.PersonBuilder();

        String fullName = reader.getAttributeValue(null, "name");
        if (fullName != null) {
            String[] parts = fullName.trim().split("\\s+");
            personBuilder.firstName(parts[0]);
            personBuilder.lastName(parts[1]);
        }

        String id = reader.getAttributeValue(null, "id");
        if (id != null) {
            personBuilder.id(new Person.PersonId(id));
        }

        for (reader.next(); reader.hasNext(); reader.next()) {
            int event = reader.getEventType();
            switch (event) {
                case XMLStreamConstants.START_ELEMENT:
                    switch (reader.getLocalName()) {
                        case "id":
                            readId(personBuilder);
                            break;
                        case "firstname":
                            readFirstName(personBuilder);
                            break;
                        case "family-name":
                        case "surname":
                            readLastName(personBuilder);
                            break;
                        case "fullname":
                            readFullName(personBuilder);
                            break;
                        case "gender":
                            readGender(personBuilder);
                            break;
                        case "wife":
                        case "husband":
                        case "spouce":
                            readSpouse(personBuilder);
                            break;
                        case "siblings":
                            readSiblings(personBuilder);
                            break;
                        case "children":
                            readChildren(personBuilder);
                            break;
                        case "father":
                        case "mother":
                        case "parent":
                            readParent(personBuilder);
                            break;
                        case "siblings-number":
                            readSiblingsNumber(personBuilder);
                            break;
                        case "children-number":
                            readChildrenNumber(personBuilder);
                            break;
                        default:
                            throw new RuntimeException("Unknown person property: " + reader.getLocalName());
                    }
                    break;
                case XMLStreamConstants.END_ELEMENT:
                    return Optional.of(personBuilder);
            }
        }

        return Optional.of(personBuilder);
    }

    private void readId(Person.PersonBuilder personBuilder) throws XMLStreamException {
        readValuedTag().ifPresent(val -> personBuilder.id(new Person.PersonId(val)));
    }

    private void readFirstName(Person.PersonBuilder personBuilder) throws XMLStreamException {
        readValuedTag().ifPresent(val -> personBuilder.firstName(val));
    }

    private void readLastName(Person.PersonBuilder personBuilder) throws XMLStreamException {
        readValuedTag().ifPresent(val -> personBuilder.lastName(val));
    }

    private void readFullName(Person.PersonBuilder personBuilder) throws XMLStreamException {
        for (reader.next(); reader.hasNext(); reader.next()) {
            int event = reader.getEventType();
            switch (event) {
                case XMLStreamConstants.START_ELEMENT:
                    switch (reader.getLocalName()) {
                        case "first":
                            readValuedTag().ifPresent(val -> personBuilder.firstName(val));
                            break;
                        case "family":
                            readValuedTag().ifPresent(val -> personBuilder.lastName(val));
                            break;
                        default:
                            throw new RuntimeException("Invalid full name");
                    }
                    break;
                case XMLStreamConstants.END_ELEMENT:
                    return;
            }
        }
    }

    private void readGender(Person.PersonBuilder personBuilder) throws XMLStreamException {
        readValuedTag().ifPresent(val -> {
            switch (val) {
                case "m":
                case "M":
                case "male":
                    personBuilder.gender(Person.Gender.MALE);
                    break;
                case "f":
                case "F":
                case "female":
                    personBuilder.gender(Person.Gender.FEMALE);
                    break;
                default:
                    throw new RuntimeException("Invalid gender");
            }
        });
    }

    private void readSpouse(Person.PersonBuilder personBuilder) throws XMLStreamException {
        Optional<Person.Gender> gender = switch (reader.getLocalName()) {
            case "husband" -> Optional.of(Person.Gender.MALE);
            case "wife" -> Optional.of(Person.Gender.FEMALE);
            case "spouce" -> Optional.empty();
            default -> throw new RuntimeException("Invalid spouse");
        };

        readValuedTag().ifPresent(val -> {
            Person.PersonBuilder.PersonReference ref = createReference(val, gender);
            personBuilder.addSpouse(ref);
        });
    }

    private void readSiblingsNumber(Person.PersonBuilder personBuilder) throws XMLStreamException {
        readValuedTag().ifPresent(val -> {
            final Integer num = Integer.parseInt(val);
            personBuilder.addVerifier(p -> {
                if (p.siblings().size() != num) {
                    throw new VerificationException("Wrong amount of siblings. Expected: " + num + " got: " + p.siblings().size());
                }
            });
        });
    }

    private void readChildrenNumber(Person.PersonBuilder personBuilder) throws XMLStreamException {
        readValuedTag().ifPresent(val -> {
            final Integer num = Integer.parseInt(val);
            personBuilder.addVerifier(p -> {
                if (p.children().size() != num) {
                    throw new VerificationException("Wrong amount of children. Expected: " + num + " got: " + p.children().size());
                }
            });
        });
    }

    private void readSiblings(Person.PersonBuilder personBuilder) throws XMLStreamException {
        readValueAttribute().ifPresent(val -> {
            for (String id : val.split("\\s+")) {
                Person.PersonBuilder.PersonReference ref = createReference(id, Optional.empty());
                personBuilder.addSibling(ref);
            }
        });

        for (reader.next(); reader.hasNext(); reader.next()) {
            int event = reader.getEventType();
            switch (event) {
                case XMLStreamConstants.START_ELEMENT:
                    Optional<Person.Gender> gender = switch (reader.getLocalName()) {
                        case "brother" -> Optional.of(Person.Gender.MALE);
                        case "sister" -> Optional.of(Person.Gender.FEMALE);
                        case "sibling" -> Optional.empty();
                        default -> throw new RuntimeException("Invalid sibling");
                    };

                    readValuedTag().ifPresent(val -> {
                        Person.PersonBuilder.PersonReference ref = createReference(val, gender);
                        personBuilder.addSibling(ref);
                    });
                    break;
                case XMLStreamConstants.END_ELEMENT:
                    return;
            }
        }
    }

    private void readChildren(Person.PersonBuilder personBuilder) throws XMLStreamException {
        readValueAttribute().ifPresent(val -> {
            for (String id : val.split("\\s+")) {
                Person.PersonBuilder.PersonReference ref = createReference(id, Optional.empty());
                personBuilder.addChild(ref);
            }
        });

        for (reader.next(); reader.hasNext(); reader.next()) {
            int event = reader.getEventType();
            switch (event) {
                case XMLStreamConstants.START_ELEMENT:
                    Optional<Person.Gender> gender = switch (reader.getLocalName()) {
                        case "son" -> Optional.of(Person.Gender.MALE);
                        case "daughter" -> Optional.of(Person.Gender.FEMALE);
                        case "child" -> Optional.empty();
                        default -> throw new RuntimeException("Invalid child");
                    };

                    readValuedTag().ifPresent(val -> {
                        Person.PersonBuilder.PersonReference ref = createReference(val, gender);
                        personBuilder.addChild(ref);
                    });
                    break;
                case XMLStreamConstants.END_ELEMENT:
                    return;
            }
        }
    }

    private void readParent(Person.PersonBuilder personBuilder) throws XMLStreamException {
        Optional<Person.Gender> gender = switch (reader.getLocalName()) {
            case "mother" -> Optional.of(Person.Gender.FEMALE);
            case "father" -> Optional.of(Person.Gender.MALE);
            case "parent" -> Optional.empty();
            default -> throw new RuntimeException("Invalid parent");
        };

        readValuedTag().ifPresent(val -> {
            Person.PersonBuilder.PersonReference ref = createReference(val, gender);
            personBuilder.addParent(ref);
        });
    }

    private Optional<String> normalizeValue(String raw) {
        return Optional.ofNullable(raw)
                .map(String::strip)
                .filter(v -> !v.isEmpty() && !v.equals("UNKNOWN") && !v.equals("NONE"));
    }

    private Optional<String> readValueAttribute() {
        String raw = reader.getAttributeValue(null, "value");
        if (raw == null) {
            raw = reader.getAttributeValue(null, "val");
        }
        if (raw == null) {
            raw = reader.getAttributeValue(null, "id");
        }
        return normalizeValue(raw);
    }

    private Optional<String> readValuedTag() throws XMLStreamException {
        Optional<String> attrValue = readValueAttribute();
        String text = reader.getElementText();
        return attrValue.or(() -> normalizeValue(text));
    }

    private Person.PersonBuilder.PersonReference createReference(String raw, Optional<Person.Gender> gender) {
        if (raw.matches("P\\d+")) {
            return new Person.PersonBuilder.PersonReference.Id(new Person.PersonId(raw), gender);
        } else {
            String[] parts = raw.trim().split("\\s+");
            return new Person.PersonBuilder.PersonReference.FullName(new Person.FullName(parts[0], parts[1]), gender);
        }
    }
}
