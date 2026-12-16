# A virtual network with one public subnet. Inbound traffic is limited by the security
# list: SSH only from your address, HTTP and HTTPS from anywhere. The Kubernetes API
# (port 6443) is not reachable from the internet; use it through an SSH tunnel.

resource "oci_core_vcn" "main" {
  compartment_id = local.compartment_id
  display_name   = var.name
  cidr_blocks    = ["10.0.0.0/16"]
  dns_label      = "monitor"
}

resource "oci_core_internet_gateway" "main" {
  compartment_id = local.compartment_id
  vcn_id         = oci_core_vcn.main.id
  display_name   = var.name
  enabled        = true
}

resource "oci_core_route_table" "public" {
  compartment_id = local.compartment_id
  vcn_id         = oci_core_vcn.main.id
  display_name   = "${var.name}-public"

  route_rules {
    destination       = "0.0.0.0/0"
    destination_type  = "CIDR_BLOCK"
    network_entity_id = oci_core_internet_gateway.main.id
  }
}

resource "oci_core_security_list" "public" {
  compartment_id = local.compartment_id
  vcn_id         = oci_core_vcn.main.id
  display_name   = "${var.name}-public"

  egress_security_rules {
    description = "Everything out: the checks, the email provider, updates"
    destination = "0.0.0.0/0"
    protocol    = "all"
  }

  ingress_security_rules {
    description = "SSH, only from the administrator's address"
    protocol    = "6"
    source      = var.admin_cidr
    tcp_options {
      min = 22
      max = 22
    }
  }

  dynamic "ingress_security_rules" {
    for_each = { HTTP = 80, HTTPS = 443 }
    content {
      description = "${ingress_security_rules.key}, from anywhere"
      protocol    = "6"
      source      = "0.0.0.0/0"
      tcp_options {
        min = ingress_security_rules.value
        max = ingress_security_rules.value
      }
    }
  }

  ingress_security_rules {
    description = "Path MTU discovery (ICMP fragmentation needed)"
    protocol    = "1"
    source      = "0.0.0.0/0"
    icmp_options {
      type = 3
      code = 4
    }
  }
}

# Every VCN comes with a default security list that opens SSH to the whole internet.
# Nothing here uses it, but it is emptied so that nobody attaches it by mistake.
resource "oci_core_default_security_list" "unused" {
  manage_default_resource_id = oci_core_vcn.main.default_security_list_id
  display_name               = "${var.name}-default-unused"
}

resource "oci_core_subnet" "public" {
  compartment_id             = local.compartment_id
  vcn_id                     = oci_core_vcn.main.id
  display_name               = "${var.name}-public"
  cidr_block                 = "10.0.1.0/24"
  dns_label                  = "public"
  route_table_id             = oci_core_route_table.public.id
  security_list_ids          = [oci_core_security_list.public.id]
  prohibit_public_ip_on_vnic = false
}
