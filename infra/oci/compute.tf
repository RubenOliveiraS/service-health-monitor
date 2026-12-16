# One Ampere A1 (ARM) virtual machine with Ubuntu 24.04, which installs k3s on its
# first boot (cloud-init.yaml.tftpl).

data "oci_identity_availability_domains" "all" {
  compartment_id = var.tenancy_ocid
}

# Oracle's latest Ubuntu 24.04 image for this shape (the ARM build).
data "oci_core_images" "ubuntu" {
  compartment_id           = local.compartment_id
  operating_system         = "Canonical Ubuntu"
  operating_system_version = "24.04"
  shape                    = "VM.Standard.A1.Flex"
  sort_by                  = "TIMECREATED"
  sort_order               = "DESC"
}

locals {
  cloud_init = templatefile("${path.module}/cloud-init.yaml.tftpl", {
    firewall_script   = filebase64("${path.module}/open-firewall-for-k3s.sh")
    cert_manager      = filebase64("${path.module}/../../k8s/cluster/cert-manager.yaml")
    k3s_version       = var.k3s_version
    k3s_installer_url = "https://raw.githubusercontent.com/k3s-io/k3s/${urlencode(var.k3s_version)}/install.sh"
  })
}

resource "oci_core_instance" "k3s" {
  compartment_id      = local.compartment_id
  availability_domain = data.oci_identity_availability_domains.all.availability_domains[var.availability_domain_number - 1].name
  display_name        = var.name
  shape               = "VM.Standard.A1.Flex"

  shape_config {
    ocpus         = var.ocpus
    memory_in_gbs = var.memory_gbs
  }

  source_details {
    source_type             = "image"
    source_id               = data.oci_core_images.ubuntu.images[0].id
    boot_volume_size_in_gbs = var.boot_volume_gbs
  }

  create_vnic_details {
    subnet_id        = oci_core_subnet.public.id
    assign_public_ip = true
    hostname_label   = "k3s"
  }

  metadata = {
    ssh_authorized_keys = var.ssh_public_key
    user_data           = base64encode(local.cloud_init)
  }

  # Only the authenticated version 2 of the instance metadata service, which is
  # harder to abuse through a request forgery in an application.
  instance_options {
    are_legacy_imds_endpoints_disabled = true
  }

  lifecycle {
    # A newer Ubuntu image, a new SSH key or a change to cloud-init must not replace
    # the machine (and the database on its disk): all three only matter on the first
    # boot. Replacing it is a deliberate `terraform apply -replace`.
    ignore_changes = [source_details[0].source_id, metadata]

    precondition {
      condition     = var.availability_domain_number >= 1 && var.availability_domain_number <= length(data.oci_identity_availability_domains.all.availability_domains)
      error_message = "This region has fewer availability domains than availability_domain_number."
    }
    precondition {
      condition     = length(data.oci_core_images.ubuntu.images) > 0
      error_message = "No Ubuntu 24.04 image for VM.Standard.A1.Flex was found in this region."
    }
  }
}
