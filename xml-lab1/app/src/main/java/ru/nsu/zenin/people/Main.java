package ru.nsu.zenin.people;

import java.util.Optional;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamException;
import java.io.FileInputStream;

public class Main {
    public static void main(String[] args) throws Exception {
        PeopleDatabase.PeopleDatabaseBuilder peopleDbBuilder = PeopleDatabase.builder();

        XMLInputFactory inputFactory = XMLInputFactory.newInstance();
        XMLStreamReader reader = inputFactory.createXMLStreamReader(new FileInputStream(args[0]));
        try (PeopleReader peopleReader = new PeopleReader(reader)) {
            for (Optional<Person.PersonBuilder> b = peopleReader.next(); b.isPresent(); b = peopleReader.next()) {
                peopleDbBuilder.add(b.get());
            }
        }

        peopleDbBuilder.build();
    }
}
