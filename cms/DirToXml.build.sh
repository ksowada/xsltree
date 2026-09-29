javac -d bin src/main/java/eu/ardoid/cms/DirToXml.java
echo "Main-Class: eu.ardoid.cms.DirToXml" > manifest.txt
jar cfm DirToXml.jar manifest.txt -C bin .

