package ru.nsu.zenin.people;

import java.util.Optional;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamWriter;
import javax.xml.stream.XMLStreamException;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.BufferedOutputStream;

public class Main {
    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            System.err.println("Expected 2 arguments, found: " + args.length);
            System.exit(-1);
        }

        try {
            PeopleDatabase.PeopleDatabaseBuilder peopleDbBuilder = PeopleDatabase.builder();

            XMLInputFactory inputFactory = XMLInputFactory.newInstance();
            XMLStreamReader reader = inputFactory.createXMLStreamReader(new FileInputStream(args[0]));
            try (PeopleReader peopleReader = new PeopleReader(reader)) {
                for (Optional<Person.PersonBuilder> b = peopleReader.next(); b.isPresent(); b = peopleReader.next()) {
                    peopleDbBuilder.add(b.get());
                }
            }

            PeopleDatabase db = peopleDbBuilder.build();

            XMLOutputFactory outputFactory = XMLOutputFactory.newInstance();
            XMLStreamWriter writer = outputFactory.createXMLStreamWriter(new BufferedOutputStream(new FileOutputStream(args[1])));
            try (PeopleWriter peopleWriter = new PeopleWriter(writer)) {
                peopleWriter.write(db);
            }
        } catch (XMLStreamException e) {
            System.err.println("XML error: " + e);
            System.exit(-1);
        } catch (Exception e) {
            System.err.println("Error: " + e);
            System.exit(-1);
        }
    }
}
