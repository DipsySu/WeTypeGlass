package org.xmlpull.v1;

import java.io.InputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/** Only the pull-parser operations used by LegacyPrefsXml. */
public class XmlPullParser {
    public static final String FEATURE_PROCESS_NAMESPACES = "namespaces";
    public static final int END_DOCUMENT = XMLStreamReader.END_DOCUMENT;
    public static final int START_TAG = XMLStreamReader.START_ELEMENT;
    private XMLStreamReader reader;
    private final XMLInputFactory factory = XMLInputFactory.newFactory();

    public void setFeature(String name, boolean enabled) {
        factory.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, enabled);
    }

    public void setInput(InputStream in, String encoding) throws XMLStreamException {
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        reader = factory.createXMLStreamReader(in, encoding);
    }

    public int getEventType() { return reader.getEventType(); }
    public String getName() { return reader.getLocalName(); }
    public String getAttributeValue(String ns, String name) { return reader.getAttributeValue(ns, name); }
    public String nextText() throws XMLStreamException { return reader.getElementText(); }
    public int next() throws XMLStreamException { return reader.next(); }
}
