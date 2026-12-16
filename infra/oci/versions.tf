terraform {
  required_version = ">= 1.10"

  required_providers {
    oci = {
      source  = "oracle/oci"
      version = "~> 9.15"
    }
    time = {
      source  = "hashicorp/time"
      version = "~> 0.14"
    }
  }

  # State stays on your machine (terraform.tfstate, ignored by git). It holds the
  # backup upload URL, so treat it as a secret. A team would keep it in a remote
  # backend with locking instead.
}

# Credentials come from the OCI CLI configuration file (~/.oci/config), never from
# this code or its variables.
provider "oci" {
  config_file_profile = var.oci_profile
  region              = var.region
}
