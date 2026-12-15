import { Link } from "react-router-dom";
import Badge from "../ui/Badge";
import type { Order } from "../../../types/type";
import { formatDateTime, formatMoney } from "../../../utils/format";
import { ORDER_ACTOR, RETURN_STATUS, SHIPMENT_STATUS } from "../../../utils/labels";

interface Props {
  order: Order;
  busy: boolean;
  onConfirm: () => void;
  onCreateShipment: () => void;
  onCancel: () => void;
  onApproveReturn: () => void;
  onRejectReturn: () => void;
}

const btn = "rounded border px-2.5 py-[3px] text-[12.5px] font-medium disabled:opacity-50";
const primary = `${btn} border-[#C62028] bg-[#C62028] text-white hover:bg-[#a51b22]`;
const outline = `${btn} border-gray-300 bg-white hover:bg-gray-100`;
const danger = `${btn} border-red-300 bg-white text-red-700 hover:bg-red-50`;

/**
 * Khối "Xử lý đơn" ở chi tiết hóa đơn: chỉ hiện các bước cửa hàng được làm ở trạng thái hiện tại.
 * Các bước của đơn vị vận chuyển (lấy hàng, giao hàng) chỉ hiển thị để theo dõi.
 */
function OrderProcessPanel({ order, busy, onConfirm, onCreateShipment, onCancel, onApproveReturn, onRejectReturn }: Props) {
  const shipment = order.shipment;
  const waitingPickup = shipment?.status === "READY_TO_PICK";

  const step = (() => {
    switch (order.status) {
      case -1:
        return (
          <p className="text-gray-600">
            Chờ khách thanh toán MoMo
            {order.paymentExpiresAt ? ` (hạn ${formatDateTime(order.paymentExpiresAt)})` : ""}. Khi cổng thanh toán báo
            thành công, đơn tự sang “Chờ xác nhận”; quá hạn thì hệ thống tự hủy.
          </p>
        );
      case 0:
        return (
          <div className="flex flex-wrap gap-1.5">
            <button type="button" disabled={busy} onClick={onConfirm} className={primary}>
              ✓ Xác nhận đơn
            </button>
            <button type="button" disabled={busy} onClick={onCancel} className={danger}>
              Hủy đơn
            </button>
          </div>
        );
      case 1:
        return (
          <div className="space-y-1.5">
            {waitingPickup ? (
              <p className="text-gray-600">
                Đã bàn giao cho đơn vị vận chuyển, đang chờ shipper đến lấy hàng. Khi lấy hàng, đơn tự sang “Đang giao”.
              </p>
            ) : (
              <p className="text-gray-600">Đóng gói xong thì tạo vận đơn để bàn giao cho đơn vị vận chuyển.</p>
            )}
            <div className="flex flex-wrap gap-1.5">
              {!waitingPickup && (
                <button type="button" disabled={busy} onClick={onCreateShipment} className={primary}>
                  🚚 Tạo vận đơn (bàn giao ĐVVC)
                </button>
              )}
              <button type="button" disabled={busy} onClick={onCancel} className={danger}>
                Hủy đơn
              </button>
            </div>
          </div>
        );
      case 2:
        return (
          <p className="text-gray-600">
            Đơn vị vận chuyển đang giao. “Giao thành công” / “Giao thất bại” do đơn vị vận chuyển báo về, cửa hàng không
            chuyển thủ công.
          </p>
        );
      case 3:
        return order.returnStatus === "REQUESTED" ? (
          <div className="space-y-1.5 rounded border border-amber-300 bg-amber-50 p-2">
            <div>
              <b>Khách yêu cầu trả hàng</b>
              {order.returnRequestedAt ? ` (${formatDateTime(order.returnRequestedAt)})` : ""}: {order.returnReason}
            </div>
            <div className="flex flex-wrap gap-1.5">
              <button type="button" disabled={busy} onClick={onApproveReturn} className={primary}>
                Duyệt trả hàng
              </button>
              <button type="button" disabled={busy} onClick={onRejectReturn} className={outline}>
                Từ chối
              </button>
            </div>
          </div>
        ) : (
          <p className="text-gray-600">
            Giao thành công{order.deliveredAt ? ` lúc ${formatDateTime(order.deliveredAt)}` : ""}. Khách được yêu cầu trả
            hàng trong 7 ngày.
            {order.returnStatus === "REJECTED" && " Đã từ chối yêu cầu trả hàng."}
          </p>
        );
      case 4:
        return (
          <p className="text-gray-600">
            Hủy bởi <b>{ORDER_ACTOR[order.cancelledBy ?? ""]?.label ?? "-"}</b>
            {order.cancelReason ? `: ${order.cancelReason}` : ""}
          </p>
        );
      case 5:
        return <p className="text-gray-600">Đã nhận lại hàng và hoàn tiền. Lý do trả: {order.returnReason ?? "-"}</p>;
      case 6:
        return <p className="text-gray-600">Giao thất bại, hàng đã hoàn về kho (đã cộng lại tồn kho).</p>;
      default:
        return null;
    }
  })();

  return (
    <div className="space-y-2 border-t border-gray-200 pt-2">
      <div>
        <div className="mb-1 font-semibold text-gray-700">Xử lý đơn</div>
        {step}
        {order.returnStatus && order.status !== 3 && (
          <div className="mt-1">
            <Badge tone={RETURN_STATUS[order.returnStatus]?.tone}>{RETURN_STATUS[order.returnStatus]?.label}</Badge>
          </div>
        )}
      </div>

      {shipment && (
        <div>
          <div className="mb-1 flex items-center justify-between">
            <span className="font-semibold text-gray-700">Vận đơn</span>
            <Link to="/carrier" target="_blank" className="text-[12px] text-blue-700 hover:underline">
              Trang đơn vị vận chuyển (giả lập) ↗
            </Link>
          </div>
          <div className="grid grid-cols-[110px_1fr] gap-y-[3px]">
            <span className="text-gray-500">Mã vận đơn</span>
            <span className="font-semibold">{shipment.trackingCode}</span>
            <span className="text-gray-500">Đơn vị</span>
            <span>{shipment.carrier}</span>
            <span className="text-gray-500">Trạng thái</span>
            <span>
              <Badge tone={SHIPMENT_STATUS[shipment.status]?.tone}>{shipment.statusLabel}</Badge>
            </span>
            <span className="text-gray-500">Thu hộ (COD)</span>
            <span>{shipment.codAmount > 0 ? formatMoney(shipment.codAmount) : "Không (đã thanh toán online)"}</span>
            <span className="text-gray-500">NV bàn giao</span>
            <span>{shipment.createdByName ?? "-"}</span>
          </div>
          {shipment.events.length > 0 && (
            <ol className="mt-1.5 space-y-1 border-l border-gray-300 pl-3 text-[12px]">
              {shipment.events.map((e, i) => (
                <li key={i}>
                  <span className="text-gray-500">{formatDateTime(e.createdAt)}</span> – {e.description}
                  {e.location ? <span className="text-gray-500"> ({e.location})</span> : ""}
                </li>
              ))}
            </ol>
          )}
        </div>
      )}
    </div>
  );
}

export default OrderProcessPanel;
