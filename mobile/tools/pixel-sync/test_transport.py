"""The physical-device preflight must fail before installation on an unverified transport."""
import unittest

from run import pixel_transport, require_pixel


INSTANCE = "adb-PIXEL123-abcdef"
SERVICE = INSTANCE + "._adb-tls-connect._tcp"
ADDRESS = "192.0.2.20:43561"
ADVERT = f"{INSTANCE}\t_adb-tls-connect._tcp.\t{ADDRESS}"
ONLINE = f"{SERVICE} device product:blazer model:Pixel_10_Pro device:blazer transport_id:37"


class PixelTransportTests(unittest.TestCase):
    def test_verified_endpoint_selects_the_named_transport_not_the_ip_transport(self):
        devices = f"{ADDRESS} device transport_id:92\n{ONLINE}\nUSB_OTHER device usb:1-2 transport_id:6"
        self.assertEqual("37", pixel_transport(SERVICE, ADDRESS, ADVERT, devices))
        self.assertEqual("37", pixel_transport(SERVICE, None, "", devices))

    def test_no_fallback_to_network_address_or_unrelated_service(self):
        other = "adb-OTHER-abcdef"
        for services, devices in [
            ("", f"{ADDRESS} device transport_id:92"),
            (ADVERT, f"{ADDRESS} device transport_id:92"),
            (ADVERT.replace(ADDRESS, "192.0.2.21:43561"), ONLINE),
            (ADVERT.replace(INSTANCE, other), ONLINE),
            (ADVERT.replace("_adb-tls-connect", "_adb"), ONLINE),
            (ADVERT.replace("_adb-tls-connect", "_adb-tls-pairing"), ONLINE),
            (ADVERT + "\n" + ADVERT.replace(INSTANCE, other), ONLINE),
            (ADVERT, ONLINE.replace(" device product:", " unauthorized product:")),
            (ADVERT, ONLINE.replace("product:blazer", "usb:1-2")),
        ]:
            with self.subTest(services=services,devices=devices), self.assertRaises(ValueError):
                pixel_transport(SERVICE, ADDRESS, services, devices)
        for serial in [ADDRESS, "emulator-5554", "USB-SERIAL"]:
            with self.subTest(serial=serial), self.assertRaises(ValueError):
                pixel_transport(serial, None, ADVERT, ONLINE)

    def test_model_and_paired_identity_are_required_and_qemu_is_refused(self):
        require_pixel("Pixel 10 Pro", "", "0", SERVICE, INSTANCE, "PIXEL123")
        require_pixel("Pixel 10 Pro", "0", "", SERVICE, "", "PIXEL123")
        for model, boot, kernel, guid, serial in [
            ("Pixel 10", "", "", INSTANCE, "PIXEL123"),
            ("Pixel 10 Pro", "1", "", INSTANCE, "PIXEL123"),
            ("Pixel 10 Pro", "", "1", INSTANCE, "PIXEL123"),
            ("Pixel 10 Pro", "", "", "adb-OTHER-abcdef", "PIXEL123"),
            ("Pixel 10 Pro", "", "", "", "OTHER"),
            ("Pixel 10 Pro", "", "", "", ""),
        ]:
            with self.subTest(model=model, boot=boot, kernel=kernel, guid=guid, serial=serial), self.assertRaises(ValueError):
                require_pixel(model, boot, kernel, SERVICE, guid, serial)


if __name__ == "__main__":
    unittest.main()
