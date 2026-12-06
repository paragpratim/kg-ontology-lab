package org.fusadora.codegraph.graph;

import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;

public final class Vocabulary {
    public static final String NS = "https://fusadora.org/kg-ontology-lab/java#";
    public static final String INSTANCE = "https://fusadora.org/kg-ontology-lab/instance/";

    private Vocabulary() {
    }

    public static Resource type(Model model, String localName) {
        return model.createResource(NS + localName);
    }

    public static Property property(Model model, String localName) {
        return model.createProperty(NS + localName);
    }
}
