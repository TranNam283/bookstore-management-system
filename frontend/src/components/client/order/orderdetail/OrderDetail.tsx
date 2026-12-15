import BreadCrumb from "../../BreadCrumb";
import OrderInfo from "./OrderInfo";
import SideBarMenu from "../../SideMenuBar";
import { useNavigate, useParams } from "react-router-dom";
import useGetCurrentUser from "../../../../hooks/useGetCurrentUser";
import useGetOrder from "../../../../hooks/client/useGetOrder";
import { useEffect } from "react";
import toast from "react-hot-toast";
import useCustomerOrderActions from "../../../../hooks/client/useCustomerOrderActions";
function OrderDetail() {
  const navigate = useNavigate();
  const { code } = useParams();
  const { user, isLoading: isLoadingUser } = useGetCurrentUser("client");
  const { order, isLoading, mutate } = useGetOrder(user?.id || "", code as string);
  const actions = useCustomerOrderActions(user?.id, () => mutate());

  const array = [
    {
      name: "Trang chủ",
      href: "/",
    },
    {
      name: "Đơn hàng",
      href: "/order",
    },
    {
      name: `Mã đơn ${code}`,
    },
  ];

  useEffect(() => {
    // chờ tải xong tài khoản và đơn hàng (mở thẳng link / F5 thì tài khoản chưa có ngay)
    if (isLoadingUser || !user?.id || isLoading) return;

    if (!order) {
      toast.error("Đơn hàng không tìm thấy");
      navigate("/order");
    }
  }, [isLoadingUser, user?.id, isLoading, order, navigate]);

  return (
    <>
      <BreadCrumb items={array} />

      <section className="mb-[40px]">
        <div className="w-full max-w-[1200px] mx-auto">
          <div className="flex justify-center flex-wrap gap-5">
            <SideBarMenu />

            <OrderInfo
              order={order}
              isLoading={isLoading || !order}
              busy={actions.isLoading}
              onCancel={actions.cancelOrder}
              onPayAgain={actions.payAgain}
              onRequestReturn={actions.requestReturn}
            />
          </div>
        </div>
      </section>
    </>
  );
}

export default OrderDetail;
