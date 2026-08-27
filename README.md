# GadgetLab

GadgetLab is an Android application for inspecting and configuring the Linux USB gadget stack on a rooted Android device.
It provides a Kotlin and Jetpack Compose interface over ConfigFS, FunctionFS, and USB device controller (UDC) state.

## Current features

- Inspect ConfigFS gadgets, descriptors, strings, configurations, function instances, attributes, and symlink composition.
- Edit the function composition of each supported gadget configuration using per-instance cards.
- Bind a gadget to an available UDC or leave it unbound.
- Collect root, device, UDC, ConfigFS, FunctionFS, and SELinux diagnostics.

## Device Requirements

- Android 7.0 (API 24) or newer.
- A working `su` implementation compatible with libsu 6.0.0.
- ConfigFS mounted with USB gadget support (`usb_gadget`).
- At least one controller under `/sys/class/udc` for USB activation.
- A kernel and device USB controller that support the requested gadget functions.

The presence of a ConfigFS function directory does not guarantee that the Android framework, vendor services, kernel, or USB controller can operate that function.

## Known limitations

- Function support and attribute layout vary between kernels and ROMs.
- Android or vendor USB services may rewrite ConfigFS after GadgetLab applies a configuration. GadgetLab does not yet coordinate with every Android USB HAL or vendor daemon.

## Acknowledgements

GadgetLab uses [libsu](https://github.com/topjohnwu/libsu) by John Wu for root shell and root-service integration.

The idea of GadgetLab was inspired by [USB Gadget Tool](https://github.com/tejado/android-usb-gadget/)by Google.

The initial implementation of Mass USB Storage was inspired by this article - https://doc-en.rvspace.org/VisionFive2/DG_USB/JH7110_SDK/gadget_as_mass_storage.html