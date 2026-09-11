/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package eu.ardoid.cms;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

public class DirToXml {

    public static void main(String[] args) {
        // Pfade hier anpassen oder als Argumente übergeben
//        String targetDirPath = "C:/MeinProjekt/Ordner"; 
//        String outputXmlPath = "input.xml";
//
//        try {
//            createDirListing(targetDirPath, outputXmlPath);
//            System.out.println("XML erfolgreich erstellt: " + outputXmlPath);
//        } catch (Exception e) {
//            e.printStackTrace();
//        }
    }

    public static void createDirListing(File sourceDir, File outputFile) 
            throws ParserConfigurationException, TransformerException, IOException {
        
        Path rootPath = sourceDir.toPath().toAbsolutePath().normalize();
        
        DocumentBuilderFactory docFactory = DocumentBuilderFactory.newInstance();
        DocumentBuilder docBuilder = docFactory.newDocumentBuilder();
        Document doc = docBuilder.newDocument();

        // Rekursiver Aufbau des DOM-Baums
        Element rootElement = buildXmlTree(doc, rootPath.toFile());
        doc.appendChild(rootElement);

        // XML in Datei schreiben (mit Einrückung)
        // Erzwingt die integrierte JDK-Implementierung und umgeht die Classpath-Suche
        TransformerFactory transformerFactory = TransformerFactory.newInstance(
            "com.sun.org.apache.xalan.internal.xsltc.trax.TransformerFactoryImpl", 
            null
        );
        Transformer transformer = transformerFactory.newTransformer();
        transformer.setOutputProperty(OutputKeys.INDENT, "yes");
        transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "4");
        transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");

        DOMSource source = new DOMSource(doc);
        StreamResult result = new StreamResult(outputFile);
        transformer.transform(source, result);
    }

    private static Element buildXmlTree(Document doc, File currentFile) {
        boolean isDir = currentFile.isDirectory();
        String tagName = isDir ? "directory" : "file";
        
        Element element = doc.createElement(tagName);
        element.setAttribute("name", currentFile.getName());
        element.setAttribute("absolutePath", currentFile.getAbsolutePath());

        if (isDir) {
            File[] files = currentFile.listFiles();
            if (files != null) {
                for (File child : files) {
                    // Ignoriere symbolische Links oder System-Dateien falls nötig
                    element.appendChild(buildXmlTree(doc, child));
                }
            }
        }
        
        return element;
    }
}