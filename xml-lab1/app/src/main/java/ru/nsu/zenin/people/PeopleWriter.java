package ru.nsu.zenin.people;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import ru.nsu.zenin.people.Person.Gender;
import ru.nsu.zenin.people.Person.PersonId;

public class PeopleWriter implements AutoCloseable {
    private final XMLStreamWriter writer;

    public PeopleWriter(XMLStreamWriter writer) {
        this.writer = writer;
    }

    @Override
    public void close() throws XMLStreamException {
        writer.close();
    }

    public void write(PeopleDatabase database) throws XMLStreamException {
        Map<PersonId, Person> people = database.getPeople();

        writer.writeStartDocument(StandardCharsets.UTF_8.name(), "1.0");
        writer.writeCharacters("\n");

        writer.writeStartElement("people");
        writer.writeAttribute("count", String.valueOf(people.size()));
        writer.writeCharacters("\n");
        for (Person person : people.values()) {
            writePerson(writer, person, people);
        }
        writer.writeEndElement();

        writer.writeEndDocument();
        writer.flush();
    }

    private static void writePerson(XMLStreamWriter writer, Person person, Map<PersonId, Person> people)
            throws XMLStreamException {
        indent(writer, 1);
        writer.writeStartElement("person");
        writer.writeAttribute("id", person.id().val());
        writer.writeCharacters("\n");

        writeName(writer, person);
        writeElement(writer, 2, "gender", person.gender().name());

        if (person.spouse().isPresent()) {
            Person spouse = requirePerson(people, person.spouse().get());
            String tag = switch (spouse.gender()) {
                case MALE -> "husband";
                case FEMALE -> "wife";
            };
            writePersonRef(writer, 2, tag, spouse.id());
        }

        writeReferences(writer, "parents", person.parents(), people, "father", "mother");
        writeReferences(writer, "siblings", person.siblings(), people, "brother", "sister");
        writeReferences(writer, "children", person.children(), people, "son", "daughter");

        indent(writer, 1);
        writer.writeEndElement();
        writer.writeCharacters("\n");
    }

    private static void writeName(XMLStreamWriter writer, Person person) throws XMLStreamException {
        indent(writer, 2);
        writer.writeStartElement("name");
        writer.writeCharacters("\n");

        writeElement(writer, 3, "first", person.name().first());
        writeElement(writer, 3, "last", person.name().last());

        indent(writer, 2);
        writer.writeEndElement();
        writer.writeCharacters("\n");
    }

    private static void writeReferences(
            XMLStreamWriter writer,
            String groupTag,
            Set<PersonId> refIds,
            Map<PersonId, Person> people,
            String maleTag,
            String femaleTag
    ) throws XMLStreamException {
        if (refIds.isEmpty()) {
            return;
        }

        List<Person> targets = refIds.stream()
                .map(id -> requirePerson(people, id))
                .toList();

        indent(writer, 2);
        writer.writeStartElement(groupTag);
        writer.writeAttribute("count", String.valueOf(targets.size()));
        writer.writeCharacters("\n");

        for (Person target : targets) {
            String tag = switch (target.gender()) {
                case MALE -> maleTag;
                case FEMALE -> femaleTag;
            };
            writePersonRef(writer, 3, tag, target.id());
        }

        indent(writer, 2);
        writer.writeEndElement();
        writer.writeCharacters("\n");
    }

    private static void writePersonRef(
            XMLStreamWriter writer,
            int depth,
            String tagName,
            PersonId id
    ) throws XMLStreamException {
        indent(writer, depth);
        writer.writeEmptyElement(tagName);
        writer.writeAttribute("id", id.val());
        writer.writeCharacters("\n");
    }

    private static void writeElement(
            XMLStreamWriter writer,
            int depth,
            String tagName,
            String value
    ) throws XMLStreamException {
        indent(writer, depth);
        writer.writeStartElement(tagName);
        writer.writeCharacters(value);
        writer.writeEndElement();
        writer.writeCharacters("\n");
    }

    private static Person requirePerson(Map<PersonId, Person> people, PersonId id) {
        Person target = people.get(id);
        if (target == null) {
            throw new IllegalStateException("Person not found: " + id.val());
        }
        return target;
    }

    private static void indent(XMLStreamWriter writer, int depth) throws XMLStreamException {
        writer.writeCharacters("  ".repeat(depth));
    }
}
