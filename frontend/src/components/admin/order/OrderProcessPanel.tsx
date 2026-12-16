import Badge from "../ui/Badge";
import type { Order } from "../../../types/type";
import { formatDateTime } from "../../../utils/format";
import { ORDER_ACTOR, RETURN_STATUS } from "../../../utils/labels";

interface Props {
  order: Order;
  busy: boolean;
  onConfirm: () => void;
  onShip: () => void;
  onDelivered: () => void;
  onDeliveryFailed: () => void;
  onCancel: () => void;
  onApproveReturn: () => void;
  onRejectReturn: () => void;
}

const btn = "rounded border px-2.5 py-[3px] text-[12.5px] font-medium disabled:opacity-50";
const primary = `${btn} border-[#C62028] bg-[#C62028] text-white hover:bg-[#a51b22]`;
const outline = `${btn} border-gray-300 bg-white hover:bg-gray-100`;
const danger = `${btn} border-red-300 bg-white text-red-700 hover:bg-red-50`;

/**
 * Khối "Xử lý đơn" ở chi tiết hóa đơn: chỉ hiện nút của bước kế tiếp, nên nhân viên làm lần lượt
 * Xác nhận -> Giao hàng -> Giao thành công (hoặc Giao thất bại), không nhảy bước.
 */
function OrderProcessPanel({
  order,
  busy,
  onConfirm,
  onShip,
  onDelivered,
  onDeliveryFailed,
  onCancel,
  onApproveReturn,
  onRejectReturn,
}: Props) {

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
            <p className="text-gray-600">Đóng gói xong thì bấm “Giao hàng”: hệ thống tự lập phiếu xuất kho.</p>
            <div className="flex flex-wrap gap-1.5">
              <button type="button" disabled={busy} onClick={onShip} className={primary}>
                🚚 Giao hàng
              </button>
              <button type="button" disabled={busy} onClick={onCancel} className={danger}>
                Hủy đơn
              </button>
            </div>
          </div>
        );
      case 2:
        return (
          <div className="space-y-1.5">
            <p className="text-gray-600">Đơn đang được giao. Khách nhận hàng thì bấm “Giao thành công”.</p>
            <div className="flex flex-wrap gap-1.5">
              <button type="button" disabled={busy} onClick={onDelivered} className={primary}>
                ✓ Giao thành công
              </button>
              <button type="button" disabled={busy} onClick={onDeliveryFailed} className={danger}>
                Giao thất bại
              </button>
            </div>
          </div>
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

    </div>
  );
}

export default OrderProcessPanel;
