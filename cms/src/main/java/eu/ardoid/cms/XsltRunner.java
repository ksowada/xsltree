/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package eu.ardoid.cms;

import net.sf.saxon.TransformerFactoryImpl;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import java.io.File;
import java.util.Collections;
import java.util.Map;

public class XsltRunner {
    public static void transform(File xmlInput, File xsltInput, File xmlOutput) throws Exception {
        transform(xmlInput, xsltInput, xmlOutput, Collections.emptyMap());
    }
    /**
     * Führt eine XSLT-Transformation mit Parametern aus.
     * 
     * @param xmlInput  Eingabe-XML
     * @param xsltInput XSLT-Stylesheet
     * @param xmlOutput Ziel-Datei
     * @param params    Map mit Parametern (Name -> Wert)
     */
    public static void transform(File xmlInput, File xsltInput, File xmlOutput, Map<String, Object> params) throws Exception {
        TransformerFactory factory = new TransformerFactoryImpl();
        Transformer transformer = factory.newTransformer(new StreamSource(xsltInput));

        // Parameter an den Transformer übergeben
        if (params != null) {
            for (Map.Entry<String, Object> entry : params.entrySet()) {
                transformer.setParameter(entry.getKey(), entry.getValue());
            }
        }

        // Transformation ausführen
        transformer.transform(new StreamSource(xmlInput), new StreamResult(xmlOutput));
    }
}
