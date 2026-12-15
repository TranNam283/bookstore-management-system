import { useCallback, useEffect, useMemo, useState } from "react";
import Image from "../../Image";
import Loading from "../../Loading";
import Overplay from "../Overplay";
import ProductBuyList from "./ProductBuyList";
import ShippingInfoForm from "./ShippingInfoForm";
import PaymentMethod from "./PaymentMethod";
import useGetCurrentUser from "../../../hooks/useGetCurrentUser";
import useGetCart from "../../../hooks/client/useGetCart";
import { Link, useNavigate } from "react-router-dom";
import useGetAddresses from "../../../hooks/client/useGetAddresses";
import type { Address } from "../../../types/type";
import useGetProvinces from "../../../hooks/useGetProvincesVN";
import { MdOutlineKeyboardBackspace } from "react-icons/md";
import toast from "react-hot-toast";
import useAddOrder from "../../../hooks/client/useAddOrder";
import usePaymentMomo from "../../../hooks/client/usePaymentMomo";
import { validatePhone } from "../../../utils/validatePhone";
import axios from "axios";
import VoucherBox from "./VoucherBox";
import OrderPromotionHint from "../cart/OrderPromotionHint";
import type { OrderQuote } from "../../../types/type";

function CheckoutForm() {
  const navigate = useNavigate();
  const { provinces } = useGetProvinces();
  const { user, isLoading: isLoadingCurrentUser } = useGetCurrentUser("client");
  const {
    cart,
    isLoading: isLoadingCart,
    mutate: mutateCart,
  } = useGetCart(user?.id || "");
  const { addresses } = useGetAddresses(user?.id || "");
  const { addOrder, isLoading: isLoadingAdd } = useAddOrder(user?.id || "");
  const { createPaymentMomo, isLoading: isLoadingPaymentMomo } =
    usePaymentMomo();

  const [data, setData] = useState({
    fullname: "",
    phone: "",
    speaddress: "",
    city: "",
    ward: "",
  });
  const [paymethod, setPaymethod] = useState<string>("");
  const [isOrderPlaced, setIsOrderPlaced] = useState<boolean>(false);
  // voucher: mã đã áp + báo giá từ server (server tự tính lại, không tin giá phía client)
  const [voucherCode, setVoucherCode] = useState<string | null>(null);
  const [quote, setQuote] = useState<OrderQuote | null>(null);
  const [voucherError, setVoucherError] = useState<string | null>(null);
  const [applying, setApplying] = useState(false);

  // lấy những sản phẩm không đủ số lượng mua (số lượng mua > số lượng tồn kho)
  const outOfStockItems = useMemo(() => {
    if (!cart?.items) return [];
    return cart.items.filter((item) => item.quantity > item.stock);
  }, [cart?.items]);

  useEffect(() => {
    if (isLoadingCart || isLoadingCurrentUser || isOrderPlaced) return;

    if (!cart?.items.length || !cart) {
      toast.error("Không có gì trong giỏ hết");
      navigate("/cart");
      return;
    }

    if (outOfStockItems.length > 0) {
      toast.error(
        "Một số sản phẩm không đủ hàng so với số lượng bạn muốn mua trong giỏ hàng"
      );
      navigate("/cart");
    }
  }, [
    cart,
    outOfStockItems,
    navigate,
    isLoadingCart,
    isLoadingCurrentUser,
    isOrderPlaced,
  ]);

  const totalPrice = useMemo(() => {
    return (
      cart?.items.reduce((sum, item) => {
        const finalPrice =
          item.discount > 0 ? item.price - item.discount : item.price;

        return sum + finalPrice * item.quantity;
      }, 0) || 0
    );
  }, [cart?.items]);

  const cartKey = (cart?.items ?? []).map((i) => `${i.bookId}:${i.quantity}`).join(",");

  const applyVoucher = useCallback(
    async (code: string) => {
      if (!cart?.items.length) return;
      setApplying(true);
      try {
        const res = await axios.post<OrderQuote>(`${import.meta.env.VITE_BACKEND_URL}/api/voucher/apply`, {
          code,
          userId: user?.id,
          items: cart.items.map((i) => ({ bookId: i.bookId, quantity: i.quantity })),
        });
        if (res.data.voucherError) {
          setVoucherError(res.data.voucherError);
          setVoucherCode(null);
          setQuote(null);
        } else {
          setVoucherError(null);
          setVoucherCode(res.data.voucherCode ?? code);
          setQuote(res.data);
          toast.success(`Đã áp dụng mã ${res.data.voucherCode ?? code}`);
        }
      } catch (err: any) {
        setVoucherError(err?.response?.data?.message || "Không kiểm tra được mã giảm giá");
      } finally {
        setApplying(false);
      }
    },
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [cartKey, user?.id],
  );

  // giỏ hàng đổi -> tính lại giảm giá của mã đang áp
  useEffect(() => {
    if (voucherCode && !isOrderPlaced) applyVoucher(voucherCode);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [cartKey]);

  // báo giá không kèm mã: khuyến mãi theo hóa đơn tự áp dụng theo giá trị giỏ hàng
  const [orderQuote, setOrderQuote] = useState<OrderQuote | null>(null);
  useEffect(() => {
    if (!cart?.items.length || isOrderPlaced) return;
    axios
      .post<OrderQuote>(`${import.meta.env.VITE_BACKEND_URL}/api/voucher/apply`, {
        code: "",
        userId: user?.id,
        items: cart.items.map((i) => ({ bookId: i.bookId, quantity: i.quantity })),
      })
      .then((res) => setOrderQuote(res.data))
      .catch(() => setOrderQuote(null));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [cartKey, user?.id]);

  const currentQuote = quote ?? orderQuote;
  const orderDiscount = currentQuote?.orderDiscount ?? 0;
  const voucherDiscount = quote?.voucherDiscount ?? 0;
  const finalTotal = Math.max(0, totalPrice - orderDiscount - voucherDiscount);

  const handleChange = useCallback(
    (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) => {
      const { name, value } = e.target;
      setData((prev) => ({ ...prev, [name]: value }));
    },
    []
  );

  const handleGetAddress = useCallback((address: Address | null) => {
    if (address) {
      setData({
        fullname: address.fullname,
        phone: address.phone,
        speaddress: address.speaddress,
        city: address.city,
        ward: address.ward,
      });
    } else {
      setData({ fullname: "", phone: "", speaddress: "", city: "", ward: "" });
    }
  }, []);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();

    if (!paymethod) {
      toast.error("Vui lòng chọn phương thức thanh toán");
      return;
    }

    if (finalTotal < 10000 && paymethod === "momo") {
      toast.error(
        "Tổng giá trị đơn hàng của bạn dưới 10.000đ, nên bạn chỉ có thể chọn hình thức thanh toán khi nhận hàng"
      );
      setPaymethod("cod");
      return;
    }

    if (cart?.items.length === 0) {
      toast.error("Không có gì trong giỏ hết");
      navigate("/cart");
      return;
    }

    if (!validatePhone(data.phone)) {
      toast.error("Số điện thoại không hợp lệ");
      return;
    }

    const items = cart?.items.map((item) => {
      return {
        bookId: item.bookId,
        quantity: item.quantity,
        price: item.price,
        discount: item.discount,
      };
    });

    if (paymethod === "cod") {
      try {
        const res = await addOrder({
          fullname: data.fullname,
          phone: data.phone,
          speaddress: data.speaddress,
          city: data.city,
          ward: data.ward,
          paymethod: paymethod,
          items: items!,
          voucherCode,
        });

        setIsOrderPlaced(true);
        navigate(`/order-result?result=successful&orderCode=${res.orderCode}`);

        mutateCart({ items: [] }, false);
      } catch (err: any) {
        toast.error(err?.response?.data?.message || err?.response?.data?.msg || "Đặt hàng thất bại");
      }
    } else if (paymethod === "momo") {
      try {
        const res = await addOrder({
          fullname: data.fullname,
          phone: data.phone,
          speaddress: data.speaddress,
          city: data.city,
          ward: data.ward,
          paymethod: paymethod,
          items: items!,
          voucherCode,
        });

        setIsOrderPlaced(true);
        try {
          // chuyển sang trang thanh toán MoMo (chế độ giả lập: trang MoMo giả lập của web)
          const momoResponse = await createPaymentMomo(res.orderCode);
          window.location.href = momoResponse.payUrl;
        } catch (payErr: any) {
          // đơn đã tạo (chờ thanh toán): khách thanh toán lại trong chi tiết đơn hàng
          toast.error(
            payErr?.response?.data?.message ||
              "Chưa mở được trang thanh toán MoMo, bạn có thể thanh toán lại trong mục Đơn hàng",
          );
          navigate(`/order/${res.orderCode}`);
        }
      } catch (err: any) {
        toast.error(err?.response?.data?.message || "Đặt hàng thất bại");
      }
    }
  };

  return (
    <section className="my-[40px] px-[15px] text-black">
      <div className="mx-auto max-w-[1200px] w-full">
        <Link to={"/"}>
          <Image
            source={"/assets/logo.png"}
            alt={"logo"}
            className={"w-[100px]"}
            loading="eager"
          />
        </Link>

        <hr className="border-gray-300 my-[15px]" />

        <form onSubmit={handleSubmit}>
          <div className="grid lg:grid-cols-2 gap-[40px]">
            <div className="order-last lg:order-first space-y-[15px]">
              <div className="space-y-[30px]">
                <ShippingInfoForm
                  data={data}
                  setData={setData}
                  onGetAddress={handleGetAddress}
                  onChange={handleChange}
                  addresses={addresses ?? []}
                  provinces={provinces ?? []}
                />

                <PaymentMethod
                  paymethod={paymethod}
                  setPaymethod={setPaymethod}
                />

                <div className="flex justify-between items-center">
                  <button className="text-[0.9rem] rounded-md bg-[#C62028] px-4 py-2 font-medium text-white">
                    Đặt hàng
                  </button>

                  <Link
                    to={"/cart"}
                    className="text-[0.95rem] rounded-md bg-transparent px-4 py-2 font-medium text-[#C62028] border border-[#C62028]"
                  >
                    <div className="flex gap-[5px] items-center">
                      <MdOutlineKeyboardBackspace size={25} /> Giỏ hàng
                    </div>
                  </Link>
                </div>
              </div>
            </div>

            <div className="order-first lg:order-last space-y-[15px] lg:sticky lg:top-0 lg:self-start">
              <ProductBuyList productsInCart={cart?.items ?? []} />

              <hr className="border-gray-300" />

              <div className="flex items-center justify-between font-medium ">
                <h5>Phí giao hàng:</h5>
                <h5>Miễn phí</h5>
              </div>

              <VoucherBox
                userId={user?.id}
                appliedCode={voucherCode}
                applying={applying}
                error={voucherError}
                onApply={applyVoucher}
                onRemove={() => {
                  setVoucherCode(null);
                  setQuote(null);
                  setVoucherError(null);
                }}
              />

              <div className="flex items-center justify-between font-medium">
                <h5>Tạm tính (đã gồm khuyến mãi sản phẩm):</h5>
                <h5>{totalPrice.toLocaleString("vi-VN")}₫</h5>
              </div>

              {orderDiscount > 0 && (
                <div className="flex items-center justify-between font-medium text-[#C62028]">
                  <h5>Khuyến mãi hóa đơn{currentQuote?.orderPromotionName ? ` (${currentQuote.orderPromotionName})` : ""}:</h5>
                  <h5>-{orderDiscount.toLocaleString("vi-VN")}₫</h5>
                </div>
              )}

              <OrderPromotionHint amount={totalPrice} />

              {voucherCode && (
                <div className="flex items-center justify-between font-medium text-[#C62028]">
                  <h5>Giảm voucher {voucherCode}:</h5>
                  <h5>-{voucherDiscount.toLocaleString("vi-VN")}₫</h5>
                </div>
              )}

              <div className="flex items-center justify-between font-semibold">
                <h5>Tổng cộng:</h5>
                <h5>{finalTotal.toLocaleString("vi-VN")}₫</h5>
              </div>
            </div>
          </div>
        </form>
      </div>

      {(isLoadingCart || isLoadingAdd || isLoadingPaymentMomo) && (
        <Overplay IndexForZ={50}>
          <Loading height={0} size={55} color="white" thickness={8} />
          <h4 className="text-white">Vui lòng chờ trong giây lát...</h4>
        </Overplay>
      )}
    </section>
  );
}

export default CheckoutForm;
