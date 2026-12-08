package com.rutaexpress.notify.viewmodel;

import com.rutaexpress.notify.model.EventEnvelope;
import com.rutaexpress.notify.model.IdempotencyStore;
import com.rutaexpress.notify.model.ShippingLabel;
import com.rutaexpress.notify.model.WarehouseTicket;
import com.rutaexpress.notify.view.EmailNotificationView;
import com.rutaexpress.notify.view.PdfNotificationView;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;

@Service
public class WarehouseNotificationViewModel extends ValidatingNotificationProcessor {

	private final PdfNotificationView pdfView;
	private final EmailNotificationView emailView;

	public WarehouseNotificationViewModel(
		PdfNotificationView pdfView,
		EmailNotificationView emailView,
		IdempotencyStore idempotencyStore,
		Validator validator
	) {
		super(validator, idempotencyStore);
		this.pdfView = pdfView;
		this.emailView = emailView;
	}

	public void sendTicket(EventEnvelope<WarehouseTicket> event) {
		processOnce(event, ticket -> emailView.sendAttachment(
			ticket.warehouseEmail(),
			"Ticket de picking - " + ticket.shipmentId(),
			"Se adjunta el ticket de picking del envío " + ticket.shipmentId() + ".",
			"ticket-" + ticket.shipmentId() + ".pdf",
			pdfView.renderTicket(ticket)
		));
	}

	public void sendLabel(EventEnvelope<ShippingLabel> event) {
		processOnce(event, label -> emailView.sendAttachment(
			label.warehouseEmail(),
			"Etiqueta de despacho - " + label.shipmentId(),
			"Se adjunta la etiqueta del envío " + label.shipmentId() + ".",
			"etiqueta-" + label.shipmentId() + ".pdf",
			pdfView.renderLabel(label)
		));
	}
}
