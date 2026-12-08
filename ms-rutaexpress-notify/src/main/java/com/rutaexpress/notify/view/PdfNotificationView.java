package com.rutaexpress.notify.view;

import com.rutaexpress.notify.model.ShippingLabel;
import com.rutaexpress.notify.model.WarehouseTicket;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

@Component
public class PdfNotificationView {

	public byte[] renderTicket(WarehouseTicket ticket) {
		return render(
			"Ticket de picking",
			List.of(
				"Envío: " + ticket.shipmentId(),
				"Servicio: " + ticket.serviceName(),
				"Destinatario: " + ticket.recipientName(),
				"Dirección: " + ticket.recipientAddress(),
				"Paquete: " + ticket.packageDescription()
			)
		);
	}

	public byte[] renderLabel(ShippingLabel label) {
		return render(
			"Etiqueta de despacho",
			List.of(
				"Código de seguimiento: " + label.trackingCode(),
				"Envío: " + label.shipmentId(),
				"Destinatario: " + label.recipientName(),
				"Dirección: " + label.recipientAddress()
			)
		);
	}

	private byte[] render(String title, List<String> lines) {
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		Document document = new Document();
		PdfWriter.getInstance(document, output);
		document.open();
		document.add(new Paragraph(title));
		for (String line : lines) {
			document.add(new Paragraph(line));
		}
		document.close();
		return output.toByteArray();
	}
}
