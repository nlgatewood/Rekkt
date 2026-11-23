package rekkt.engine.util;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 *
 * @author nlgatewood
 * @Description Loads XML game data from the classpath (src/rekkt/lib/...)
 *
 */

public final class XmlUtil {

	private XmlUtil() {}

	/*---------------------------------------------------------------------
	 * load(resource) - Parse an XML resource, e.g. "/rekkt/lib/items/items.xml"
	 *---------------------------------------------------------------------*/
	public static Element load(String resource) {

		try(InputStream in = XmlUtil.class.getResourceAsStream(resource)) {

			if(in == null) {
				throw new IllegalStateException("Missing game data file: " + resource);
			}

			DocumentBuilderFactory dbFactory = DocumentBuilderFactory.newInstance();
			dbFactory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			Document doc = dbFactory.newDocumentBuilder().parse(in);
			doc.getDocumentElement().normalize();

			return doc.getDocumentElement();
		}
		catch(IllegalStateException e) {
			throw e;
		}
		catch(Exception e) {
			throw new IllegalStateException("Failed to parse " + resource + ": " + e.getMessage(), e);
		}
	}

	/*---------------------------------------------------------------------
	 * children(parent, tag) - Direct child elements with the given tag
	 *---------------------------------------------------------------------*/
	public static List<Element> children(Element parent, String tag) {

		List<Element> out = new ArrayList<Element>();
		NodeList nl = parent.getChildNodes();

		for(int i = 0; i < nl.getLength(); i++) {

			Node n = nl.item(i);

			if(n.getNodeType() == Node.ELEMENT_NODE && n.getNodeName().equals(tag)) {
				out.add((Element) n);
			}
		}
		return out;
	}

	public static Element child(Element parent, String tag) {

		List<Element> c = children(parent, tag);
		return c.isEmpty() ? null : c.get(0);
	}

	public static String text(Element parent, String tag, String def) {

		Element c = child(parent, tag);
		return c == null ? def : Text.collapse(c.getTextContent());
	}

	public static int integer(Element parent, String tag, int def) {

		String t = text(parent, tag, null);
		return t == null || t.isEmpty() ? def : Integer.parseInt(t);
	}

	public static boolean bool(Element parent, String tag, boolean def) {

		String t = text(parent, tag, null);
		return t == null || t.isEmpty() ? def : Boolean.parseBoolean(t);
	}
}
